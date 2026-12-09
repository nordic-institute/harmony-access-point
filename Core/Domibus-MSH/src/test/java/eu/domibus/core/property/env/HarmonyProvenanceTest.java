package eu.domibus.core.property.env;

import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.env.HarmonyProvenance.Indexes;
import eu.domibus.core.property.env.HarmonyProvenance.Publication;
import eu.domibus.core.property.HarmonyPropertyScope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static eu.domibus.core.property.env.HarmonyProvenance.DEFAULT_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.DERIVED_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.LEGACY_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.NATIVE_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.OPERATOR_INDEX;
import static eu.domibus.core.property.env.HarmonyProvenance.RESOLVE_SENTINEL;
import static eu.domibus.core.property.HarmonyPropertyScope.GLOBAL_SENTINEL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyProvenanceTest {

    private static final String DB_URL = "domibus.datasource.url";
    private static final String DB_PASSWORD = "domibus.datasource.password";
    private static final String POOL_MAX = "domibus.pool.max";
    private static final String TLS_ENABLED = "domibus.tls.enabled";
    private static final String NODE_ID = "domibus.node.id";
    private static final String ONLY_RAW = "domibus.only.raw";
    private static final String JMX_URL = "activeMQ.JMXURL";

    /** HARMONY_POOL_MAX is published under the default class, HARMONY_DB_HOST fed no key. */
    private static final Map<String, String> STANDARD_INDEXES = Map.of(
            OPERATOR_INDEX, "HARMONY_DB_URL:" + DB_URL + " HARMONY_DB_HOST",
            DERIVED_INDEX, "HARMONY_NODE_ID:" + NODE_ID,
            LEGACY_INDEX, "SSL_ENABLED:HARMONY_TLS_ENABLED:" + TLS_ENABLED,
            DEFAULT_INDEX, "HARMONY_POOL_MAX:" + POOL_MAX);

    @TempDir
    Path tempDir;

    private static HarmonyProvenance provenance(Map<String, String> indexes, Map<String, String> environment,
                                                Map<String, String> systemProperties) {
        return HarmonyProvenance.fromIndexes(HarmonyProvenance.parseIndexes(indexes), environment, systemProperties);
    }

    private static HarmonyProvenance provenance(Map<String, String> environment, Map<String, String> systemProperties) {
        return provenance(STANDARD_INDEXES, environment, systemProperties);
    }

    private static Optional<Feed> globalFeed(HarmonyProvenance provenance, String key) {
        return provenance.governingFeed(GLOBAL_SENTINEL, key);
    }

    @Test
    void environmentVariableAnswersTheBootSnapshotByExactNameOnly() {
        HarmonyProvenance provenance = provenance(
                Map.of("HARMONY_TLS_KEYSTORE_PATH", "/security/tls-keystore.p12", "HARMONY_X_FILE", "/run/secrets/x"),
                Map.of("HARMONY_TLS_KEYSTORE_PATH", "/elsewhere"));

        assertEquals("/security/tls-keystore.p12", provenance.environmentVariable("HARMONY_TLS_KEYSTORE_PATH"));
        assertNull(provenance.environmentVariable("HARMONY_X"));
        assertNull(provenance.environmentVariable("HARMONY_ABSENT"));
    }

    @Test
    void parseIndexesRecordsEveryClassByVariableAndEveryFedKeyByKey() {
        Indexes indexes = HarmonyProvenance.parseIndexes(STANDARD_INDEXES);

        assertEquals(Channel.OPERATOR, indexes.byVariable().get("HARMONY_DB_URL"));
        assertEquals(Channel.OPERATOR, indexes.byVariable().get("HARMONY_DB_HOST"));
        assertEquals(Channel.DERIVED, indexes.byVariable().get("HARMONY_NODE_ID"));
        assertEquals(Channel.LEGACY, indexes.byVariable().get("HARMONY_TLS_ENABLED"));
        assertEquals(Channel.DEFAULT, indexes.byVariable().get("HARMONY_POOL_MAX"));
        assertEquals(new Publication("HARMONY_DB_URL", Channel.OPERATOR, "", "HARMONY_DB_URL"), indexes.byKey().get(DB_URL));
        assertEquals(new Publication("HARMONY_NODE_ID", Channel.DERIVED, "", "HARMONY_NODE_ID"), indexes.byKey().get(NODE_ID));
        assertEquals(new Publication("HARMONY_TLS_ENABLED", Channel.LEGACY, "SSL_ENABLED", "HARMONY_TLS_ENABLED"),
                indexes.byKey().get(TLS_ENABLED));
        assertEquals(new Publication("HARMONY_POOL_MAX", Channel.DEFAULT, "", "HARMONY_POOL_MAX"), indexes.byKey().get(POOL_MAX));
        // a variable that fed no key has a classification and no publication
        assertEquals(Set.of(DB_URL, NODE_ID, TLS_ENABLED, POOL_MAX), indexes.byKey().keySet());
        assertTrue(indexes.nativeKeys().isEmpty());
    }

    @Test
    void parseIndexesToleratesAbsentNullAndBlankIndexes() {
        Map<String, String> indexes = new HashMap<>();
        indexes.put(OPERATOR_INDEX, null);
        indexes.put(DERIVED_INDEX, "  ");
        indexes.put(LEGACY_INDEX, "");

        Indexes parsed = HarmonyProvenance.parseIndexes(indexes);

        assertTrue(parsed.byKey().isEmpty());
        assertTrue(parsed.byVariable().isEmpty());
        assertTrue(parsed.nativeKeys().isEmpty());
    }

    @Test
    void aMultiTargetVariableFeedsEachOfItsKeys() {
        Indexes indexes = HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX, "HARMONY_X:up.multi.one HARMONY_X:up.multi.two"));

        assertEquals(new Publication("HARMONY_X", Channel.OPERATOR, "", "HARMONY_X"), indexes.byKey().get("up.multi.one"));
        assertEquals(new Publication("HARMONY_X", Channel.OPERATOR, "", "HARMONY_X"), indexes.byKey().get("up.multi.two"));
        assertEquals(Set.of("HARMONY_X"), indexes.byVariable().keySet());
    }

    /**
     * A name under two classes is a resolve that did not complete its own rules, never a merge to
     * perform here: a merge per name would keep the operator claim over a derived listing and hide
     * an incomplete resolve.
     */
    @Test
    void aNameListedUnderTwoClassesRefusesNamingBoth() {
        IllegalStateException operatorAndDerived = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX, "HARMONY_X:k.a", DERIVED_INDEX, "HARMONY_X:k.b")));
        assertTrue(operatorAndDerived.getMessage().contains(OPERATOR_INDEX + " HARMONY_X:k.a"), operatorAndDerived.getMessage());
        assertTrue(operatorAndDerived.getMessage().contains(DERIVED_INDEX + " HARMONY_X:k.b"), operatorAndDerived.getMessage());
        assertTrue(operatorAndDerived.getMessage().endsWith("refusing to start"));

        IllegalStateException derivedAndDefault = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(DERIVED_INDEX, "HARMONY_X:k.a", DEFAULT_INDEX, "HARMONY_X:k.b")));
        assertTrue(derivedAndDefault.getMessage().contains("HARMONY_X under two classes"), derivedAndDefault.getMessage());

        // a bare entry beside an entry with a key, in one class, is one variable feeding one key
        Indexes oneClass = HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX, "HARMONY_X HARMONY_X:k.a"));
        assertEquals(Set.of("HARMONY_X"), oneClass.byVariable().keySet());
        assertEquals("HARMONY_X", oneClass.byKey().get("k.a").variable());
    }

    /**
     * A key claimed twice has no single feed: the bare variable beside its companion for one key
     * (which resolve refuses as conflicting sources), two variables for one key across the
     * classes, and a native declaration beside a publication all refuse by naming both entries.
     */
    @Test
    void aKeyClaimedTwiceRefusesNamingTheEntries() {
        IllegalStateException variableAndCompanion = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX,
                        "HARMONY_DB_PASSWORD:" + DB_PASSWORD + " HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD)));
        assertTrue(variableAndCompanion.getMessage().contains("claim the property key " + DB_PASSWORD + " twice"),
                variableAndCompanion.getMessage());
        assertTrue(variableAndCompanion.getMessage().contains(OPERATOR_INDEX + " HARMONY_DB_PASSWORD:" + DB_PASSWORD),
                variableAndCompanion.getMessage());
        assertTrue(variableAndCompanion.getMessage().contains(OPERATOR_INDEX + " HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD),
                variableAndCompanion.getMessage());

        IllegalStateException acrossClasses = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX, "HARMONY_X:k.a", DERIVED_INDEX, "HARMONY_Y:k.a")));
        assertTrue(acrossClasses.getMessage().contains(DERIVED_INDEX + " HARMONY_Y:k.a"), acrossClasses.getMessage());

        // the identical entry twice is refused, never collapsed into one claim
        IllegalStateException repeated = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(OPERATOR_INDEX, "HARMONY_X:k.a HARMONY_X:k.a")));
        assertTrue(repeated.getMessage().contains("claim the property key k.a twice"), repeated.getMessage());

        IllegalStateException nativeAndPublished = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(DEFAULT_INDEX, "HARMONY_POOL_MAX:" + POOL_MAX, NATIVE_INDEX, POOL_MAX)));
        assertTrue(nativeAndPublished.getMessage().contains(NATIVE_INDEX + " " + POOL_MAX), nativeAndPublished.getMessage());
        assertTrue(nativeAndPublished.getMessage().endsWith("refusing to start"));
    }

    @Test
    void parseIndexesRefusesAMalformedEntry() {
        for (String legacy : List.of("HARMONY_TLS_ENABLED", ":HARMONY_TLS_ENABLED", "SSL_ENABLED:",
                "SSL_ENABLED:HARMONY_TLS_ENABLED:", "A:B:C:D")) {
            assertThrows(IllegalStateException.class, () -> HarmonyProvenance.parseIndexes(Map.of(LEGACY_INDEX, legacy)));
        }
        for (String single : List.of(":k.a", "HARMONY_X:", "HARMONY_X:k.a:EXTRA")) {
            for (String index : List.of(OPERATOR_INDEX, DERIVED_INDEX, DEFAULT_INDEX)) {
                assertThrows(IllegalStateException.class, () -> HarmonyProvenance.parseIndexes(Map.of(index, single)));
            }
        }
        // a catalog default is published for a key or not at all: the default index carries no
        // bare name, resolve never emits one, and an entry without its destination is malformed
        IllegalStateException bareDefault = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(DEFAULT_INDEX, "HARMONY_POOL_MAX")));
        assertTrue(bareDefault.getMessage().contains(DEFAULT_INDEX + " has a malformed entry 'HARMONY_POOL_MAX'"), bareDefault.getMessage());
        assertTrue(bareDefault.getMessage().contains("expected NAME:key"), bareDefault.getMessage());
        // the native index carries keys alone
        IllegalStateException nativeWithColon = assertThrows(IllegalStateException.class,
                () -> HarmonyProvenance.parseIndexes(Map.of(NATIVE_INDEX, "HARMONY_X:k.a")));
        assertTrue(nativeWithColon.getMessage().contains("expected a bare property key"), nativeWithColon.getMessage());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void bootSequenceRefusesWithoutTheEnvironmentSentinelEvenWhenAJvmPropertySuppliesIt(boolean jvmSentinel)
            throws Exception {
        runBootProbe("missing-sentinel", Map.of(), jvmSentinel ? Map.of(RESOLVE_SENTINEL, "1") : Map.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", ""})
    void bootSequenceReadsTheFiveIndexesOnlyFromTheEnvironment(String sentinel) throws Exception {
        Map<String, String> environment = new HashMap<>(STANDARD_INDEXES);
        environment.put(RESOLVE_SENTINEL, sentinel);
        environment.put(NATIVE_INDEX, ONLY_RAW);
        environment.putAll(Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op",
                "HARMONY_NODE_ID", "node1", "DOMIBUS_NODE_ID", "node1",
                "HARMONY_TLS_ENABLED", "true", "DOMIBUS_TLS_ENABLED", "true",
                "HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20", "DOMIBUS_ONLY_RAW", "native"));
        Map<String, String> jvmIndexes = new HashMap<>();
        for (String index : List.of(OPERATOR_INDEX, DERIVED_INDEX, LEGACY_INDEX, DEFAULT_INDEX, NATIVE_INDEX)) {
            jvmIndexes.put(index, "invalid:entry:with:too:many:parts");
        }
        runBootProbe("resolved", environment, jvmIndexes);
        runBootProbe("native-property", environment, Map.of(POOL_MAX, "99"));

        environment.put(NATIVE_INDEX, POOL_MAX);
        runBootProbe("duplicate-native", environment, Map.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {OPERATOR_INDEX, DERIVED_INDEX, LEGACY_INDEX, DEFAULT_INDEX, NATIVE_INDEX})
    void bootSequenceIgnoresAJvmIndexWhenTheEnvironmentIndexIsAbsentOrEmpty(String index) throws Exception {
        Map<String, String> properties = Map.of(index, "invalid:entry:with:too:many:parts");
        runBootProbe("empty-indexes", Map.of(RESOLVE_SENTINEL, "1"), properties);
        runBootProbe("empty-indexes", Map.of(RESOLVE_SENTINEL, "1", index, ""), properties);
    }

    private void runBootProbe(String scenario, Map<String, String> environment, Map<String, String> properties)
            throws Exception {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        properties.forEach((name, value) -> command.add("-D" + name + "=" + value));
        command.addAll(List.of("-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                HarmonyProvenanceBootProbe.class.getName(), scenario));
        properties.forEach((name, value) -> command.add(name + "=" + value));
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.environment().keySet().removeIf(name -> name.startsWith("HARMONY_")
                || name.startsWith("DOMIBUS_") || name.startsWith("domibus.") || name.startsWith("domibus_")
                || Set.of("SSL_ENABLED", "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS").contains(name));
        builder.environment().putAll(environment);
        Path output = Files.createTempFile(tempDir, "provenance-", ".log");
        Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Boot probe timed out: " + output);
            String transcript = Files.readString(output, StandardCharsets.UTF_8);
            assertEquals(0, process.exitValue(), transcript);
            assertTrue(transcript.contains("PROVENANCE_OK:" + scenario), transcript);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                assertTrue(process.waitFor(5, TimeUnit.SECONDS), "Boot probe did not terminate");
            }
        }
    }

    @Test
    void nativeKeysAreTheFifthIndexAndTheRecordsCarryEveryFedKey() {
        Map<String, String> indexes = new HashMap<>(STANDARD_INDEXES);
        indexes.put(NATIVE_INDEX, "domibus.b.key domibus.a.key");
        Indexes parsed = HarmonyProvenance.parseIndexes(indexes);

        assertEquals(Set.of("domibus.a.key", "domibus.b.key"), parsed.nativeKeys());
        assertEquals(Set.of(DB_URL, NODE_ID, TLS_ENABLED, POOL_MAX), parsed.byKey().keySet());
        // a key is served by the source of its channel and by no other: the default feed sits
        // below the store, the curated feeds above the raw spellings
        Map<String, String> environment = Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op",
                "HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20");
        HarmonyProvenance served = provenance(indexes, environment, Map.of());
        assertEquals("jdbc:op", served.curatedSource().getProperty(DB_URL));
        assertNull(served.curatedSource().getProperty(POOL_MAX));
        assertEquals("20", served.defaultSource().getProperty(POOL_MAX));
        assertNull(served.defaultSource().getProperty(DB_URL));
        assertNull(served.rawSource().getProperty(DB_URL));
        assertNull(served.rawSource().getProperty(POOL_MAX));
    }

    @Test
    void operatorFeedLocksAndNamesTheHarmonyVariable() {
        Feed feed = globalFeed(provenance(Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op"), Map.of()), DB_URL)
                .orElseThrow();

        assertEquals(Channel.OPERATOR, feed.channel());
        assertEquals("HARMONY_DB_URL", feed.variableName());
        assertTrue(feed.aboveStore());
    }

    @Test
    void legacyFeedNamesTheDeprecatedAlias() {
        Feed feed = globalFeed(provenance(Map.of("HARMONY_TLS_ENABLED", "true", "DOMIBUS_TLS_ENABLED", "true"), Map.of()), TLS_ENABLED)
                .orElseThrow();

        assertEquals(Channel.LEGACY, feed.channel());
        // the message names the deprecated variable the operator set, not the HARMONY_* name
        assertEquals("SSL_ENABLED", feed.variableName());
        assertTrue(feed.aboveStore());
    }

    @Test
    void derivedFeedLocks() {
        Feed feed = globalFeed(provenance(Map.of("HARMONY_NODE_ID", "node1", "DOMIBUS_NODE_ID", "node1"), Map.of()), NODE_ID)
                .orElseThrow();

        assertEquals(Channel.DERIVED, feed.channel());
        assertTrue(feed.aboveStore());
    }

    @Test
    void catalogDefaultFeedDoesNotLock() {
        Feed feed = globalFeed(provenance(Map.of("HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20"), Map.of()), POOL_MAX)
                .orElseThrow();

        assertEquals(Channel.DEFAULT, feed.channel());
        assertEquals("HARMONY_POOL_MAX", feed.variableName());
        assertFalse(feed.aboveStore());
    }

    @Test
    void aPublishedDefaultKeyIsNotTheRawChannel() {
        // the carrier is in the environment because the bootstrap put it there: without the index
        // the same spelling would read as a native variable and lock the UI
        HarmonyProvenance provenance = provenance(Map.of("HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20"), Map.of());

        assertEquals(Channel.DEFAULT, globalFeed(provenance, POOL_MAX).orElseThrow().channel());
        assertEquals("20", provenance.defaultSource().getProperty(POOL_MAX));
        assertNull(provenance.defaultSource().getProperty(DB_URL));
        // a default whose carrier the bootstrap did not publish feeds nothing
        assertTrue(globalFeed(provenance(Map.of("HARMONY_POOL_MAX", "20"), Map.of()), POOL_MAX).isEmpty());
    }

    @Test
    void rawSystemPropertyLocksAndNamesTheDottedKey() {
        Feed feed = globalFeed(provenance(Map.of(), Map.of(ONLY_RAW, "x")), ONLY_RAW).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals(ONLY_RAW, feed.variableName());
        assertTrue(feed.aboveStore());
    }

    @Test
    void aSystemPropertyOutranksEveryEnvironmentFeed() {
        Feed feed = globalFeed(provenance(Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op"),
                Map.of(DB_URL, "jdbc:dash-d")), DB_URL).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals(DB_URL, feed.variableName());
    }

    @Test
    void rawNativeEnvLocksAndNamesTheUpperSnakeForm() {
        Feed feed = globalFeed(provenance(Map.of("DOMIBUS_ONLY_RAW", "x"), Map.of()), ONLY_RAW).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals("DOMIBUS_ONLY_RAW", feed.variableName());
    }

    @Test
    void rawLowerFormEnvLocksAndNamesTheLowerSpelling() {
        Feed feed = globalFeed(provenance(Map.of("domibus_only_raw", "x"), Map.of()), ONLY_RAW).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals("domibus_only_raw", feed.variableName());
        assertTrue(feed.aboveStore());
    }

    @Test
    void rawCollisionNamesTheCaseKeptSpelling() {
        Feed feed = globalFeed(provenance(Map.of("domibus_only_raw", "x", "DOMIBUS_ONLY_RAW", "y"), Map.of()), ONLY_RAW)
                .orElseThrow();

        assertEquals("domibus_only_raw", feed.variableName());
    }

    /**
     * A native spelling suppressed the catalog default at resolve: the native index carries the
     * key, the bootstrap published nothing under it, and the native variable is the feed above
     * the store, never a published default.
     */
    @Test
    void aNativelyDeclaredKeyIsTheRawFeedAboveTheStore() {
        Map<String, String> indexes = Map.of(NATIVE_INDEX, POOL_MAX);
        HarmonyProvenance provenance = provenance(indexes, Map.of("HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "99"), Map.of());
        Feed feed = globalFeed(provenance, POOL_MAX).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals("DOMIBUS_POOL_MAX", feed.variableName());
        assertTrue(feed.aboveStore());
        assertNull(provenance.defaultSource().getProperty(POOL_MAX));
    }

    /**
     * The native index records a declaration resolve saw, never a value, so the key is a feed only
     * while a spelling of it is present, and presence is not value: the raw source reads, contains
     * and enumerates a natively declared key under a spelling set to the empty string, and answers
     * nothing, lists nothing and locks nothing when no spelling is present.
     */
    @Test
    void aNativeKeyWithoutAPresentSpellingIsNoFeedAndAPresentEmptyOneIs() {
        Map<String, String> indexes = Map.of(NATIVE_INDEX, POOL_MAX);

        HarmonyProvenance absent = provenance(indexes, Map.of(), Map.of());
        assertNull(absent.rawSource().getProperty(POOL_MAX));
        assertFalse(absent.rawSource().containsProperty(POOL_MAX));
        assertEquals(Set.of(), Set.of(absent.rawSource().getPropertyNames()));
        assertTrue(globalFeed(absent, POOL_MAX).isEmpty());

        HarmonyProvenance empty = provenance(indexes, Map.of("DOMIBUS_POOL_MAX", ""), Map.of());
        assertEquals("", empty.rawSource().getProperty(POOL_MAX));
        assertTrue(empty.rawSource().containsProperty(POOL_MAX));
        assertEquals(Set.of("DOMIBUS_POOL_MAX", POOL_MAX), Set.of(empty.rawSource().getPropertyNames()));
        Feed feed = globalFeed(empty, POOL_MAX).orElseThrow();
        assertEquals(Channel.RAW, feed.channel());
        assertEquals("DOMIBUS_POOL_MAX", feed.variableName());
        assertTrue(feed.aboveStore());
    }

    @Test
    void noFeedReturnsEmpty() {
        assertTrue(globalFeed(provenance(Map.of(), Map.of()), "domibus.unknown.key").isEmpty());
    }

    @Test
    void aClassedButAbsentVariableIsNotAFeed() {
        // HARMONY_DB_URL is operator-classed but not present in the environment: nothing locks it,
        // and the carrier alone is no raw declaration either
        assertTrue(globalFeed(provenance(Map.of(), Map.of()), DB_URL).isEmpty());
        assertTrue(globalFeed(provenance(Map.of("DOMIBUS_DATASOURCE_URL", "jdbc:stale"), Map.of()), DB_URL).isEmpty());
    }

    @Test
    void operatorControlledChannelsExcludeDerivedAndDefault() {
        assertTrue(Channel.OPERATOR.operatorControlled());
        assertTrue(Channel.LEGACY.operatorControlled());
        assertTrue(Channel.RAW.operatorControlled());
        assertFalse(Channel.DERIVED.operatorControlled());
        assertFalse(Channel.DEFAULT.operatorControlled());
    }

    @Test
    void classificationOfPreservesTheFullClassification() {
        HarmonyProvenance provenance = provenance(Map.of(), Map.of());

        assertEquals(Channel.OPERATOR, provenance.classificationOf("HARMONY_DB_URL"));
        assertEquals(Channel.OPERATOR, provenance.classificationOf("HARMONY_DB_HOST"));
        assertEquals(Channel.DERIVED, provenance.classificationOf("HARMONY_NODE_ID"));
        assertEquals(Channel.LEGACY, provenance.classificationOf("HARMONY_TLS_ENABLED"));
        assertEquals(Channel.DEFAULT, provenance.classificationOf("HARMONY_POOL_MAX"));
    }

    /** The plain lookup the census, the lock's variable and the material readers share. */
    @Test
    void classificationOfIsThePlainLookupWithTheCompanionFallback() {
        HarmonyProvenance provenance = provenance(Map.of(OPERATOR_INDEX, "HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD,
                LEGACY_INDEX, "SSL_ENABLED:HARMONY_TLS_ENABLED:" + TLS_ENABLED), Map.of(), Map.of());

        assertEquals(Channel.OPERATOR, provenance.classificationOf("HARMONY_DB_PASSWORD_FILE"));
        assertEquals(Channel.OPERATOR, provenance.classificationOf("HARMONY_DB_PASSWORD"));
        assertEquals(Channel.LEGACY, provenance.classificationOf("HARMONY_TLS_ENABLED"));
        assertNull(provenance.classificationOf("HARMONY_UNLISTED"));
    }

    @Test
    void operatorVariablesEnumeratesOperatorAndLegacyUnderCanonicalNames() {
        Map<String, String> environment = new HashMap<>();
        environment.put("HARMONY_DB_URL", "jdbc:op");            // operator -> in
        environment.put("HARMONY_TLS_ENABLED", "true");         // legacy -> in, under the canonical name
        environment.put("HARMONY_NODE_ID", "node1");            // derived -> out (platform-set)
        environment.put("HARMONY_POOL_MAX", "20");              // catalog default -> out (below the store)
        environment.put("DOMIBUS_DATASOURCE_URL", "jdbc:op");   // a published carrier -> out (not a HARMONY name)

        Map<String, String> variables = provenance(environment, Map.of()).operatorVariables();

        assertEquals(Map.of("HARMONY_DB_URL", "jdbc:op", "HARMONY_TLS_ENABLED", "true"), variables);
    }

    @Test
    void operatorVariablesSkipsClassedButAbsentNames() {
        // HARMONY_DB_URL is operator-classed in the indexes but absent from the environment
        assertTrue(provenance(Map.of(), Map.of()).operatorVariables().isEmpty());
    }

    /** A secret delivered as a pointer: the companion is the surface the environment and the indexes carry. */
    private static HarmonyProvenance pointerFed(String operatorIndex, String derivedIndex, Map<String, String> environment) {
        return provenance(Map.of(OPERATOR_INDEX, operatorIndex, DERIVED_INDEX, derivedIndex), environment, Map.of());
    }

    @Test
    void aPointerFedSecretLocksAndNamesTheCompanion() {
        Feed feed = globalFeed(pointerFed("HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD, "",
                Map.of("HARMONY_DB_PASSWORD_FILE", "/run/secrets/db", "DOMIBUS_DATASOURCE_PASSWORD", "s3cret")), DB_PASSWORD)
                .orElseThrow();

        assertEquals(Channel.OPERATOR, feed.channel());
        // the operator has to remove the form they set, which is the companion
        assertEquals("HARMONY_DB_PASSWORD_FILE", feed.variableName());
        assertTrue(feed.aboveStore());
    }

    /**
     * A pointer the platform published after resolve claims a destination only through an entry
     * with the key: a bare entry, without a key, for a destination another feed governs is no feed,
     * and the pointer alone publishes no carrier.
     */
    @Test
    void aPlatformPublishedPointerLocksAsDerivedOnlyThroughAnEntryWithItsKey() {
        Map<String, String> environment = Map.of("HARMONY_DB_PASSWORD_FILE",
                "/var/lib/harmony-ap/security/credentials/db.password");

        Feed feed = globalFeed(pointerFed("", "HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD, environment), DB_PASSWORD).orElseThrow();
        assertEquals(Channel.DERIVED, feed.channel());
        assertEquals("HARMONY_DB_PASSWORD_FILE", feed.variableName());
        assertTrue(feed.aboveStore());

        HarmonyProvenance bareEntry = pointerFed("", "HARMONY_DB_PASSWORD_FILE", environment);
        assertTrue(globalFeed(bareEntry, DB_PASSWORD).isEmpty());
        assertFalse(bareEntry.isDerived(DB_PASSWORD));
        assertEquals(Channel.DERIVED, bareEntry.classificationOf("HARMONY_DB_PASSWORD"));
    }

    @Test
    void classificationOfUsesTheSameFileCompanionFallbackForEveryClass() {
        // without the companion probe the material readers would take the published value for
        // one the platform owns
        Map<Channel, Map<String, String>> indexesPerChannel = Map.of(
                Channel.OPERATOR, Map.of(OPERATOR_INDEX, "HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD),
                Channel.LEGACY, Map.of(LEGACY_INDEX, "OLD_PASSWORD:HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD),
                Channel.DERIVED, Map.of(DERIVED_INDEX, "HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD));
        for (Map.Entry<Channel, Map<String, String>> entry : indexesPerChannel.entrySet()) {
            HarmonyProvenance provenance = provenance(entry.getValue(), Map.of(), Map.of());
            assertEquals(entry.getKey(), provenance.classificationOf("HARMONY_DB_PASSWORD"));
            assertNull(provenance.classificationOf("HARMONY_UNKNOWN"));
        }
    }

    @Test
    void theIndexedKeyGovernsDerivedQueryAndLegacyAliasForEveryClass() {
        Map<Channel, Map<String, String>> indexesPerChannel = Map.of(
                Channel.OPERATOR, Map.of(OPERATOR_INDEX, "HARMONY_JMX:" + JMX_URL),
                Channel.LEGACY, Map.of(LEGACY_INDEX, "OLD_JMX_URL:HARMONY_JMX:" + JMX_URL),
                Channel.DERIVED, Map.of(DERIVED_INDEX, "HARMONY_JMX:" + JMX_URL),
                Channel.DEFAULT, Map.of(DEFAULT_INDEX, "HARMONY_JMX:" + JMX_URL));
        Map<String, String> environment = Map.of(
                "HARMONY_JMX", "service:jmx:rmi:///jndi/rmi://localhost:1099/jmxrmi",
                "ACTIVEMQ_JMXURL", "service:jmx:rmi:///jndi/rmi://localhost:1099/jmxrmi");
        for (Map.Entry<Channel, Map<String, String>> entry : indexesPerChannel.entrySet()) {
            Channel channel = entry.getKey();
            HarmonyProvenance provenance = provenance(entry.getValue(), environment, Map.of());
            assertEquals(channel == Channel.DERIVED, provenance.isDerived(JMX_URL));
            assertFalse(provenance.isDerived("HARMONY_JMX"));
            Feed feed = globalFeed(provenance, JMX_URL).orElseThrow();
            assertEquals(channel, feed.channel());
            assertEquals(channel == Channel.LEGACY ? "OLD_JMX_URL" : "HARMONY_JMX", feed.variableName());
        }
        HarmonyProvenance raw = provenance(Map.of(), Map.of(), Map.of(JMX_URL, "localhost"));
        assertFalse(raw.isDerived(JMX_URL));
        assertFalse(raw.isDerived("missing"));
    }

    @Test
    void aBareEntryLeavesOtherFeedsAvailable() {
        // a set-empty row of a kind that skips the empty value: the index lists the name without a
        // key, so nothing governs the key and a raw spelling may
        for (String index : List.of(OPERATOR_INDEX, DERIVED_INDEX)) {
            HarmonyProvenance provenance = provenance(Map.of(index, "HARMONY_JMX"), Map.of("HARMONY_JMX", ""), Map.of());
            assertTrue(globalFeed(provenance, JMX_URL).isEmpty());
            assertFalse(provenance.isDerived(JMX_URL));
            HarmonyProvenance withRaw = provenance(Map.of(index, "HARMONY_JMX"), Map.of("HARMONY_JMX", ""),
                    Map.of(JMX_URL, "raw-url"));
            assertEquals(Channel.RAW, globalFeed(withRaw, JMX_URL).orElseThrow().channel());
            assertFalse(withRaw.isDerived(JMX_URL));
        }
    }

    @Test
    void theCensusListsTheCompanionWithThePathItCarries() {
        Map<String, String> variables = pointerFed("HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD, "",
                Map.of("HARMONY_DB_PASSWORD_FILE", "/run/secrets/db"))
                .operatorVariables();

        assertEquals(Map.of("HARMONY_DB_PASSWORD_FILE", "/run/secrets/db"), variables);
    }

    @Test
    void aCompanionAbsentFromTheEnvironmentIsNotAFeed() {
        assertTrue(globalFeed(pointerFed("HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD, "", Map.of()), DB_PASSWORD).isEmpty());
    }

    @Test
    void theCuratedSourceServesACompanionFedKeyAndTheOtherSourcesLeaveIt(@TempDir Path tempDir) throws IOException {
        // the index lists the companion as the surface and the bootstrap published nothing under
        // the carrier: the one reader of the file is the curated source, built once with the snapshot
        Path secret = tempDir.resolve("db.password");
        Files.writeString(secret, "from the file", StandardCharsets.UTF_8);
        HarmonyProvenance provenance = pointerFed("HARMONY_DB_PASSWORD_FILE:" + DB_PASSWORD, "",
                Map.of("HARMONY_DB_PASSWORD_FILE", secret.toString()));

        assertEquals("from the file", provenance.curatedSource().getProperty(DB_PASSWORD));
        assertTrue(provenance.curatedSource().containsProperty(DB_PASSWORD));
        assertFalse(provenance.rawSource().containsProperty(DB_PASSWORD));
        assertFalse(provenance.defaultSource().containsProperty(DB_PASSWORD));
        assertEquals(Optional.of("from the file"), provenance.environmentValue(DB_PASSWORD));
    }

    /**
     * The one environment read the pre-context reads and the provisioning run share with the
     * ladder: curated over raw over default, and nothing from the {@code -D} properties, which the
     * callers that rank them add themselves.
     */
    @Test
    void environmentValueReadsCuratedOverRawOverDefaultAndNeverTheSystemProperties() {
        Map<String, String> environment = Map.of(
                "HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op", "domibus.datasource.url", "jdbc:raw-dotted",
                "HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20",
                "DOMIBUS_ONLY_RAW", "raw");
        HarmonyProvenance provenance = provenance(environment, Map.of(DB_URL, "jdbc:dash-d", NODE_ID, "dash-d-node"));

        assertEquals(Optional.of("jdbc:op"), provenance.environmentValue(DB_URL));
        assertEquals(Optional.of("raw"), provenance.environmentValue(ONLY_RAW));
        assertEquals(Optional.of("20"), provenance.environmentValue(POOL_MAX));
        assertEquals(Optional.empty(), provenance.environmentValue(NODE_ID));
        assertEquals(Optional.empty(), provenance.environmentValue("domibus.unknown.key"));
    }

    /**
     * The lock in scope: a feed of the global scope governs the global scope alone, because a row
     * of a domain outranks it there, while the {@code -D} and the raw spellings of the scoped key
     * govern their own scope. Single tenancy resolves everything in the global scope and is the
     * cases above.
     */
    @Test
    void aGlobalFeedLocksTheGlobalScopeAndNotADomainScope() {
        HarmonyProvenance provenance = provenance(Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op",
                "DOMIBUS_ONLY_RAW", "x"), Map.of(POOL_MAX, "5"));

        assertEquals(Channel.OPERATOR, globalFeed(provenance, DB_URL).orElseThrow().channel());
        assertTrue(provenance.governingFeed("red", DB_URL).isEmpty());
        assertTrue(provenance.governingFeed(HarmonyPropertyScope.SUPER_SENTINEL, DB_URL).isEmpty());
        assertTrue(provenance.governingFeed("red", ONLY_RAW).isEmpty());
        assertTrue(provenance.governingFeed("red", POOL_MAX).isEmpty());
    }

    @Test
    void aScopedSystemPropertyOrRawSpellingLocksItsDomain() {
        HarmonyProvenance provenance = provenance(Map.of("HARMONY_DB_URL", "jdbc:op", "DOMIBUS_DATASOURCE_URL", "jdbc:op",
                "red_domibus_datasource_url", "jdbc:red", "BLUE_DOMIBUS_ONLY_RAW", "blue"), Map.of("green." + DB_URL, "jdbc:green"));

        Feed red = provenance.governingFeed("red", DB_URL).orElseThrow();
        assertEquals(Channel.RAW, red.channel());
        assertEquals("red_domibus_datasource_url", red.variableName());
        assertTrue(red.aboveStore());
        Feed blue = provenance.governingFeed("blue", ONLY_RAW).orElseThrow();
        assertEquals(Channel.RAW, blue.channel());
        assertEquals("BLUE_DOMIBUS_ONLY_RAW", blue.variableName());
        Feed green = provenance.governingFeed("green", DB_URL).orElseThrow();
        assertEquals(Channel.RAW, green.channel());
        assertEquals("green." + DB_URL, green.variableName());
        // the scoped declarations govern their own scope and nothing else
        assertTrue(provenance.governingFeed("blue", DB_URL).isEmpty());
        assertTrue(provenance.governingFeed("red", ONLY_RAW).isEmpty());
        assertEquals(Channel.OPERATOR, globalFeed(provenance, DB_URL).orElseThrow().channel());
        assertTrue(globalFeed(provenance, ONLY_RAW).isEmpty());
    }

    @Test
    void aScopedSystemPropertyLocksTheSuperScope() {
        Feed feed = provenance(Map.of(), Map.of("super." + DB_URL, "jdbc:super"))
                .governingFeed(HarmonyPropertyScope.SUPER_SENTINEL, DB_URL).orElseThrow();

        assertEquals(Channel.RAW, feed.channel());
        assertEquals("super." + DB_URL, feed.variableName());
    }
}
