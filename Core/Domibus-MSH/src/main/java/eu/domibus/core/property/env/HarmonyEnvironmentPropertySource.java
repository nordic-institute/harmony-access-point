package eu.domibus.core.property.env;

import eu.domibus.core.property.env.HarmonyProvenance.Publication;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Harmony's three environment sources over the one process environment, one channel each, in the
 * order the ladder registers them after the {@code -D} system properties.
 *
 * <p>The {@link Curated} source holds the operator, legacy and derived feeds resolve settled,
 * by property key: {@code getProperty(key)} answers the carrier the bootstrap published the value
 * under ({@link HarmonyEnvironmentNames#publishedName}) or, for a secret delivered as a file, the
 * content of the file the {@code _FILE} companion names, opened once and kept here alone, never in
 * the environment. A feed whose surface is absent from the environment is no feed: it is not
 * served, not contained and not enumerated, so the lower sources are reachable. Nothing wraps this
 * source: its values were validated at resolve time.
 *
 * <p>The {@link Raw} source takes Spring's environment name and holds the process environment
 * as set, read under the three spellings of {@link HarmonyEnvironmentNames#candidates}, the first
 * one present winning, scoped keys included. It answers null for a key resolve recorded a feed
 * for, curated or default, and never through such a feed's carrier: the exclusion lives here and
 * nowhere else, so everything the raw channel serves is raw by construction. Enumeration answers
 * the environment names as set, minus the carriers of recorded feeds, plus the keys the operator
 * declared natively while a spelling of theirs is present, so a prefix consumer finds a native
 * declaration under its key and a key no spelling carries nowhere. Absence is distinct from the
 * empty value: a variable set to the empty string is a present declaration.
 *
 * <p>The {@link Defaults} source holds the catalog defaults the bootstrap published, by key,
 * below the store: {@code getProperty(key)} the carrier, enumeration the keys. No carrier is
 * enumerated as a property name by any tier: a carrier is transport.
 */
public abstract class HarmonyEnvironmentPropertySource extends EnumerablePropertySource<Map<String, String>> {

    public static final String CURATED_NAME = "harmonyCurated";
    public static final String DEFAULTS_NAME = "harmonyDefaults";

    /** The spelling that carried the value, and the value it carried. */
    public record Match(String variableName, String value) {
    }

    private HarmonyEnvironmentPropertySource(String name, Map<String, String> environment) {
        super(name, environment);
    }

    /** The operator, legacy and derived publications by property key. */
    public static Curated curated(Map<String, String> environment, Map<String, Publication> feeds) {
        return new Curated(environment, feeds);
    }

    /** The process environment, excluding recorded keys and their carriers. */
    public static Raw raw(Map<String, String> environment, Set<String> recordedKeys, Set<String> nativeKeys) {
        return new Raw(environment, recordedKeys, nativeKeys);
    }

    /** The default-class publications by property key, below the store. */
    public static Defaults defaults(Map<String, String> environment, Map<String, Publication> defaults) {
        return new Defaults(environment, defaults);
    }

    public static final class Curated extends HarmonyEnvironmentPropertySource {

        private final Map<String, Publication> publications;
        private final Map<String, String> companionValues = new ConcurrentHashMap<>();
        private final HarmonyEnvironmentSecret secrets;

        private Curated(Map<String, String> environment, Map<String, Publication> publications) {
            super(CURATED_NAME, environment);
            this.publications = Map.copyOf(publications);
            this.secrets = new HarmonyEnvironmentSecret(environment::get);
        }

        private boolean hasPublication(String key) {
            Publication publication = publications.get(key);
            return publication != null && getSource().containsKey(publication.surface());
        }

        @Override
        public Object getProperty(String key) {
            if (!hasPublication(key)) {
                return null;
            }
            Publication publication = publications.get(key);
            if (!publication.companionFed()) {
                return getSource().get(HarmonyEnvironmentNames.publishedName(key));
            }
            return companionValues.computeIfAbsent(key, unused -> secrets.read(publication.variable()));
        }

        @Override
        public boolean containsProperty(String name) {
            return hasPublication(name);
        }

        @Override
        public String[] getPropertyNames() {
            return publications.keySet().stream().filter(this::hasPublication).toArray(String[]::new);
        }
    }

    static final class Raw extends HarmonyEnvironmentPropertySource {

        private final Set<String> recordedKeys;
        private final Set<String> recordedCarriers;
        private final Set<String> nativeKeys;

        private Raw(Map<String, String> environment, Set<String> recordedKeys, Set<String> nativeKeys) {
            super(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, environment);
            this.recordedKeys = Set.copyOf(recordedKeys);
            Set<String> carriers = new LinkedHashSet<>();
            for (String key : recordedKeys) {
                carriers.add(HarmonyEnvironmentNames.publishedName(key));
            }
            this.recordedCarriers = Set.copyOf(carriers);
            this.nativeKeys = Set.copyOf(nativeKeys);
        }

        /** The winning raw spelling, excluding keys and carriers of recorded feeds. */
        public Optional<Match> match(String key) {
            if (recordedKeys.contains(key)) {
                return Optional.empty();
            }
            for (String form : HarmonyEnvironmentNames.candidates(key)) {
                if (recordedCarriers.contains(form)) {
                    continue;
                }
                String value = getSource().get(form);
                if (value != null) {
                    return Optional.of(new Match(form, value));
                }
            }
            return Optional.empty();
        }

        @Override
        public Object getProperty(String name) {
            return match(name).map(Match::value).orElse(null);
        }

        @Override
        public boolean containsProperty(String name) {
            return match(name).isPresent();
        }

        @Override
        public String[] getPropertyNames() {
            List<String> names = new ArrayList<>();
            for (String variable : getSource().keySet()) {
                if (!recordedCarriers.contains(variable)) {
                    names.add(variable);
                }
            }
            for (String key : nativeKeys) {
                if (match(key).isPresent() && !names.contains(key)) {
                    names.add(key);
                }
            }
            return names.toArray(String[]::new);
        }
    }

    static final class Defaults extends HarmonyEnvironmentPropertySource {

        private final Map<String, Publication> publications;

        private Defaults(Map<String, String> environment, Map<String, Publication> publications) {
            super(DEFAULTS_NAME, environment);
            this.publications = Map.copyOf(publications);
        }

        private boolean hasPublication(String key) {
            Publication publication = publications.get(key);
            return publication != null && getSource().containsKey(publication.surface())
                    && getSource().containsKey(HarmonyEnvironmentNames.publishedName(key));
        }

        @Override
        public Object getProperty(String name) {
            return hasPublication(name) ? getSource().get(HarmonyEnvironmentNames.publishedName(name)) : null;
        }

        @Override
        public boolean containsProperty(String name) {
            return hasPublication(name);
        }

        @Override
        public String[] getPropertyNames() {
            return publications.keySet().stream().filter(this::hasPublication).toArray(String[]::new);
        }
    }
}
