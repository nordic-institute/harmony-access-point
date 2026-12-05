package eu.domibus.core.property.env;

import eu.domibus.api.property.HarmonyPropertyProvenance;
import eu.domibus.core.property.HarmonyPropertyScope;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * The boot snapshot of the resolved environment: which feed governs a property key in a given
 * scope and thereby whether the admin UI must lock it, and the three environment sources the
 * resolution ladder registers. The feed never comes from the store: a stored row is the
 * UI-ownership signal, env presence is the lock signal, and this class derives both from the boot
 * env snapshot and the resolve class indexes.
 *
 * <p>The resolve class indexes are the environment variables through which {@code harmony-env
 * resolve} publishes what it settled. An index entry asserts a feed resolve settled whose surface
 * exists when resolve ends, or a declaration resolve classified. {@code HARMONY_CLASS_OPERATOR} and
 * {@code HARMONY_CLASS_DERIVED} carry space-separated entries: {@code NAME:key} for every property
 * key the variable fed, the key spelled exactly as the application registers it, and the bare
 * {@code NAME} for a variable that fed no key. {@code HARMONY_CLASS_LEGACY} carries
 * {@code OLD:NEW:key} and bare {@code OLD:NEW} entries naming the deprecated alias that fed each
 * renamed variable. {@code HARMONY_CLASS_DEFAULT} carries {@code NAME:key} entries only: a catalog
 * default is published for a key or not at all. {@code HARMONY_CLASS_NATIVE} carries the keys the
 * operator declared natively, under which the bootstrap published nothing.
 * {@code HARMONY_RESOLVE_DONE=1} marks a completed resolve. The indexes hold names only, never
 * values. The bootstrap publishes each fed key's value under its carrier, the upper underscore
 * fold of the key ({@link HarmonyEnvironmentNames#publishedName}), and a secret delivered as a
 * file keeps its {@code _FILE} companion as the surface the index names. The channel is determined by
 * index membership, never by value comparison (the operator-sets-the-default-value edge would
 * silently break the lock).
 *
 * <p>A JVM without the sentinel refuses to start: no resolve ran, so nothing is classified and the
 * whole operator surface would be silently dropped. {@link #fromBootIndexes} enforces that, so a
 * manual start reports its real cause.
 */
public class HarmonyProvenance implements HarmonyPropertyProvenance {

    public static final String OPERATOR_INDEX = "HARMONY_CLASS_OPERATOR";
    public static final String DERIVED_INDEX = "HARMONY_CLASS_DERIVED";
    public static final String LEGACY_INDEX = "HARMONY_CLASS_LEGACY";
    public static final String DEFAULT_INDEX = "HARMONY_CLASS_DEFAULT";
    public static final String NATIVE_INDEX = "HARMONY_CLASS_NATIVE";
    public static final String RESOLVE_SENTINEL = "HARMONY_RESOLVE_DONE";

    public enum Channel {
        /** A HARMONY_* operator value. Locks the UI. */
        OPERATOR,
        /** A HARMONY_* value fed through a deprecated alias. Locks the UI. */
        LEGACY,
        /**
         * A native OS environment variable in one of its three spellings, or a {@code -D} system
         * property under the dotted key. Locks the UI.
         */
        RAW,
        /** A platform-computed (harmony-env resolve) value. Outranks the store, locks the UI. */
        DERIVED,
        /** The catalog default the bootstrap published. Below the store, never locks. */
        DEFAULT;

        public boolean operatorControlled() {
            return this == OPERATOR || this == LEGACY || this == RAW;
        }
    }

    /** A resolved feed: the channel and the variable the lock message names. */
    public record Feed(Channel channel, String variableName) {

        /** Operator/legacy/raw/derived: the feed outranks the store and the UI shows the property locked. */
        public boolean aboveStore() {
            return channel != Channel.DEFAULT;
        }

        public boolean operatorControlled() {
            return channel.operatorControlled();
        }
    }

    /**
     * The feed resolve settled for one property key: the HARMONY variable that fed it, under which
     * channel, the deprecated alias for a legacy feed (empty otherwise), and the surface the index
     * names, which is the variable itself or its {@code _FILE} companion when the value was
     * delivered as a file. The companion represents the variable: it decides the feed's existence,
     * and it is the name a lock message must give the operator, because it is the one they have to
     * remove.
     */
    public record Publication(String variable, Channel channel, String legacyAlias, String surface) {

        /** Whether the value travels as a file the companion names, never under the carrier. */
        public boolean companionFed() {
            return !surface.equals(variable);
        }

        /** The name the lock message gives: the deprecated alias the operator set, else the surface. */
        public String lockVariable() {
            return channel == Channel.LEGACY && !legacyAlias.isEmpty() ? legacyAlias : surface;
        }
    }

    /**
     * The five indexes, parsed and validated once: the publications by property key, the
     * classifications by indexed HARMONY name, and the keys the operator declared natively.
     */
    public record Indexes(Map<String, Publication> byKey, Map<String, Channel> byVariable,
                          Set<String> nativeKeys) {

        public Indexes {
            byKey = Collections.unmodifiableMap(new LinkedHashMap<>(byKey));
            byVariable = Collections.unmodifiableMap(new LinkedHashMap<>(byVariable));
            nativeKeys = Collections.unmodifiableSet(new LinkedHashSet<>(nativeKeys));
        }
    }

    private final Indexes indexes;
    private final Map<String, String> environment;
    private final Map<String, String> systemProperties;
    private final HarmonyEnvironmentPropertySource curatedSource;
    private final HarmonyEnvironmentPropertySource.Raw rawSource;
    private final HarmonyEnvironmentPropertySource defaultSource;

    /**
     * @param indexes          the parsed resolve class indexes
     * @param environment      the process environment: the HARMONY_* variables, the carriers the
     *                         bootstrap published and the raw spellings
     * @param systemProperties the {@code -D} system properties (the raw channel, above every
     *                         environment feed)
     */
    private HarmonyProvenance(Indexes indexes, Map<String, String> environment, Map<String, String> systemProperties) {
        this.indexes = indexes;
        this.environment = environment;
        this.systemProperties = systemProperties;
        Map<String, Publication> curated = new LinkedHashMap<>();
        Map<String, Publication> defaults = new LinkedHashMap<>();
        for (Map.Entry<String, Publication> entry : indexes.byKey().entrySet()) {
            if (entry.getValue().channel() == Channel.DEFAULT) {
                defaults.put(entry.getKey(), entry.getValue());
            } else {
                curated.put(entry.getKey(), entry.getValue());
            }
        }
        this.curatedSource = HarmonyEnvironmentPropertySource.curated(environment, curated);
        this.rawSource = HarmonyEnvironmentPropertySource.raw(environment, indexes.byKey().keySet(), indexes.nativeKeys());
        this.defaultSource = HarmonyEnvironmentPropertySource.defaults(environment, defaults);
    }

    /** The curated source: the operator, legacy and derived feeds by key, above the raw spellings. */
    public HarmonyEnvironmentPropertySource curatedSource() {
        return curatedSource;
    }

    /** The raw source: the process environment under Spring's name, minus the carriers of recorded feeds. */
    public HarmonyEnvironmentPropertySource rawSource() {
        return rawSource;
    }

    /** The default source: the catalog defaults the bootstrap published, below the store. */
    public HarmonyEnvironmentPropertySource defaultSource() {
        return defaultSource;
    }

    /**
     * The single boot snapshot: the sentinel and five indexes come from the resolved process
     * environment. Native property keys also accept the JVM's {@code -D} properties.
     *
     * @throws IllegalStateException when {@link #RESOLVE_SENTINEL} is absent (no resolve ran)
     */
    public static HarmonyProvenance fromBootIndexes() {
        requireResolveRan();
        return fromIndexes(parseIndexes(System.getenv()), System.getenv(), asStringMap(System.getProperties()));
    }

    /** Builds the snapshot from parsed indexes, the environment and native JVM properties. */
    public static HarmonyProvenance fromIndexes(Indexes indexes, Map<String, String> environment,
                                                Map<String, String> systemProperties) {
        return new HarmonyProvenance(indexes, environment, systemProperties);
    }

    /**
     * Parses the five indexes out of the given environment (an absent or blank index is empty) and
     * refuses, on the raw entries and before any grouping, what no completed resolve publishes: a
     * key claimed by two entries, the native index included, or a HARMONY name listed under two
     * classes. A malformed entry is a platform bug that fails fast too.
     */
    public static Indexes parseIndexes(Map<String, String> environment) {
        return new IndexParser().parseIndexes(environment);
    }

    private static final class IndexParser {

        private final Map<String, Publication> byKey = new LinkedHashMap<>();
        private final Map<String, Channel> byVariable = new LinkedHashMap<>();
        private final Map<String, String> claimedBy = new LinkedHashMap<>();
        private final Map<String, String> classifiedBy = new LinkedHashMap<>();

        private Indexes parseIndexes(Map<String, String> environment) {
            parse(environment, OPERATOR_INDEX, Channel.OPERATOR, 1, true);
            parse(environment, DERIVED_INDEX, Channel.DERIVED, 1, true);
            parse(environment, LEGACY_INDEX, Channel.LEGACY, 2, true);
            parse(environment, DEFAULT_INDEX, Channel.DEFAULT, 1, false);
            Set<String> nativeKeys = new LinkedHashSet<>();
            for (String key : tokens(environment.get(NATIVE_INDEX))) {
                if (key.contains(":")) {
                    throw new IllegalStateException("Harmony class index " + NATIVE_INDEX + " has a malformed entry '" + key
                            + "' (expected a bare property key), refusing to start");
                }
                refuseSecondClaim(key, NATIVE_INDEX + " " + key);
                nativeKeys.add(key);
            }
            return new Indexes(byKey, byVariable, nativeKeys);
        }

        private void parse(Map<String, String> environment, String indexName, Channel channel,
                           int nameParts, boolean bareAdmitted) {
            for (String entry : tokens(environment.get(indexName))) {
                record(indexName, entry, parts(indexName, entry, nameParts, bareAdmitted), channel, nameParts);
            }
        }

        private void record(String indexName, String entry, String[] parts, Channel channel, int nameParts) {
            String indexedName = parts[nameParts - 1];
            String legacyAlias = channel == Channel.LEGACY ? parts[0] : "";
            String describedEntry = indexName + " " + entry;
            String earlier = classifiedBy.putIfAbsent(indexedName, describedEntry);
            if (earlier != null && !earlier.startsWith(indexName + " ")) {
                throw new IllegalStateException("The Harmony class indexes list " + indexedName + " under two classes ('"
                        + earlier + "' and '" + describedEntry + "'), refusing to start");
            }
            byVariable.putIfAbsent(indexedName, channel);
            if (parts.length == nameParts) {
                return;
            }
            String key = parts[nameParts];
            refuseSecondClaim(key, describedEntry);
            byKey.put(key, new Publication(HarmonyEnvironmentSecret.variableName(indexedName), channel, legacyAlias, indexedName));
        }

        private void refuseSecondClaim(String key, String describedEntry) {
            String earlier = claimedBy.putIfAbsent(key, describedEntry);
            if (earlier != null) {
                throw new IllegalStateException("The Harmony class indexes claim the property key " + key + " twice ('"
                        + earlier + "' and '" + describedEntry + "'), refusing to start");
            }
        }

        private static String[] parts(String indexName, String entry, int nameParts, boolean bareAdmitted) {
            String[] parts = entry.split(":", -1);
            boolean wellFormed = parts.length == nameParts + 1 || (bareAdmitted && parts.length == nameParts);
            for (String part : parts) {
                wellFormed &= !part.isEmpty();
            }
            if (!wellFormed) {
                String grammar = (nameParts == 2 ? "OLD:NEW" : "NAME") + (bareAdmitted ? "[:key]" : ":key");
                throw new IllegalStateException("Harmony class index " + indexName + " has a malformed entry '" + entry
                        + "' (expected " + grammar + "), refusing to start");
            }
            return parts;
        }
    }

    /**
     * The single highest feed governing the property key in the given scope, or empty when nothing
     * above the factory floor governs it there. The scope is the resolution scope of the operation,
     * derived by {@link HarmonyPropertyScope}: in the global scope a {@code -D} property outranks
     * every environment feed, an operator, legacy or derived publication whose surface is present
     * outranks the raw spellings, a raw spelling the environment carries, a natively declared key's
     * included, outranks a published catalog default, and a published default sits below the
     * store. A key no present spelling carries is no feed, whether or not it was declared natively
     * at resolve. In a domain or the super scope only the {@code -D} and the raw spellings of the
     * scoped key govern: a global feed locks no other scope, because a row of that scope outranks
     * it there. A returned {@link Feed#aboveStore()} is the lock signal.
     */
    public Optional<Feed> governingFeed(String scope, String key) {
        if (!HarmonyPropertyScope.GLOBAL_SENTINEL.equals(scope)) {
            String scopedKey = HarmonyPropertyScope.servedKey(scope, key);
            if (systemProperties.containsKey(scopedKey)) {
                return Optional.of(systemPropertyFeed(scopedKey));
            }
            return rawEnvironmentFeed(scopedKey);
        }
        if (systemProperties.containsKey(key)) {
            return Optional.of(systemPropertyFeed(key));
        }
        Publication publication = indexes.byKey().get(key);
        if (publication != null) {
            if (publication.channel() == Channel.DEFAULT) {
                return defaultSource.containsProperty(key)
                        ? Optional.of(new Feed(Channel.DEFAULT, publication.variable())) : Optional.empty();
            }
            if (curatedSource.containsProperty(key)) {
                return Optional.of(new Feed(publication.channel(), publication.lockVariable()));
            }
        }
        // a publication whose surface is absent is no feed: nothing feeds the key, and the raw
        // source answers nothing for a recorded key, so only a key resolve recorded nothing for,
        // a natively declared one included, reaches the raw channel here
        return rawEnvironmentFeed(key);
    }

    @Override
    public boolean isDerived(String propertyName) {
        return governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, propertyName)
                .filter(feed -> feed.channel() == Channel.DERIVED).isPresent();
    }

    /**
     * The environment's answer for a key, the one read the pre-context reads and the provisioning
     * run share with the ladder: the curated source, else the raw source, else the default source.
     * Nothing else, so a caller that ranks {@code -D} or a floor around it adds them itself.
     */
    public Optional<String> environmentValue(String key) {
        for (HarmonyEnvironmentPropertySource source : List.of(curatedSource, rawSource, defaultSource)) {
            Object value = source.getProperty(key);
            if (value != null) {
                return Optional.of(value.toString());
            }
        }
        return Optional.empty();
    }

    /**
     * The boot environment's value of a variable by its exact name, null when the environment
     * does not carry it. This is the one read of a raw HARMONY_* value for the readers that
     * need the variable itself rather than a property key, so they see the same snapshot the
     * lock is resolved on.
     */
    public String environmentVariable(String variableName) {
        return environment.get(variableName);
    }

    /**
     * The operator-provided HARMONY_* variables of the boot snapshot, sorted by name: the classes
     * operator and legacy (a legacy-fed variable appears under its canonical renamed name,
     * the one present in the environment after resolution). Derived and default classes are
     * platform-set and excluded. This enumeration feeds the boot operator config census line.
     */
    public SortedMap<String, String> operatorVariables() {
        SortedMap<String, String> variables = new TreeMap<>();
        for (Map.Entry<String, String> candidate : environment.entrySet()) {
            if (!candidate.getKey().startsWith("HARMONY_")) {
                continue;
            }
            Channel channel = indexes.byVariable().get(candidate.getKey());
            if (channel != null && channel.operatorControlled()) {
                variables.put(candidate.getKey(), candidate.getValue());
            }
        }
        return variables;
    }

    private static void requireResolveRan() {
        if (System.getenv(RESOLVE_SENTINEL) == null) {
            throw new IllegalStateException("The resolved Harmony environment is missing: " + RESOLVE_SENTINEL
                    + " is not set. The supported start paths (the Docker entrypoint and the systemd service unit)"
                    + " run 'harmony-env resolve' and export the resolved environment before starting the JVM."
                    + " A JVM started outside them would silently drop the whole operator configuration,"
                    + " so it refuses to start instead");
        }
    }

    private static String[] tokens(String index) {
        if (index == null || index.isBlank()) {
            return new String[0];
        }
        return index.trim().split("\\s+");
    }

    /**
     * The raw feed of one key under its three spellings, through the raw source so a carrier of a
     * recorded feed is never read as a raw declaration. The feed names the spelling that carried
     * the value, which is the spelling the lock reports.
     */
    private Optional<Feed> rawEnvironmentFeed(String key) {
        return rawSource.match(key).map(match -> new Feed(Channel.RAW, match.variableName()));
    }

    /** The {@code -D} feed of a key, named by the key itself, which is the spelling the lock reports. */
    private Feed systemPropertyFeed(String key) {
        return new Feed(Channel.RAW, key);
    }

    /**
     * The classification of a HARMONY variable by the name the indexes list it under, the
     * variable itself or its {@code _FILE} companion, null for a name no index lists. This is the
     * plain lookup that serves the census, the lock's variable and the material readers, which
     * read ownership by HARMONY name and never a feed.
     */
    public Channel classificationOf(String harmonyVariable) {
        Channel channel = indexes.byVariable().get(harmonyVariable);
        if (channel != null) {
            return channel;
        }
        return indexes.byVariable().get(HarmonyEnvironmentSecret.companionName(harmonyVariable));
    }

    private static Map<String, String> asStringMap(Properties properties) {
        Map<String, String> map = new HashMap<>();
        for (String name : properties.stringPropertyNames()) {
            map.put(name, properties.getProperty(name));
        }
        return map;
    }
}
