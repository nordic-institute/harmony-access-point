package eu.domibus.core.property.env;

import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Publication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.StandardEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyEnvironmentPropertySourceTest {

    private static final String KEY = "domibus.ui.title.name";
    private static final String CASE_KEPT = "domibus_ui_title_name";
    private static final String UPPER = "DOMIBUS_UI_TITLE_NAME";
    private static final String PASSWORD_KEY = "domibus.datasource.password";
    private static final String COMPANION = "HARMONY_DB_PASSWORD_FILE";
    private static final Publication COMPANION_FED =
            new Publication("HARMONY_DB_PASSWORD", Channel.OPERATOR, "", COMPANION);
    private static final Publication TITLE_FED =
            new Publication("HARMONY_UI_TITLE", Channel.OPERATOR, "", "HARMONY_UI_TITLE");
    private static final Publication TITLE_DEFAULT =
            new Publication("HARMONY_UI_TITLE", Channel.DEFAULT, "", "HARMONY_UI_TITLE");

    @TempDir
    Path tempDir;

    private static HarmonyEnvironmentPropertySource.Raw raw(Map<String, String> environment) {
        return HarmonyEnvironmentPropertySource.raw(environment, Set.of(), Set.of());
    }

    private Path secretFile(String content) throws IOException {
        Path file = tempDir.resolve("db.password");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void theDottedSpellingIsRead() {
        assertEquals("dotted", raw(Map.of(KEY, "dotted")).getProperty(KEY));
    }

    @Test
    void theCaseKeptSpellingIsReadWhenTheDottedOneIsAbsent() {
        assertEquals("case kept", raw(Map.of(CASE_KEPT, "case kept")).getProperty(KEY));
    }

    @Test
    void theUpperSpellingIsReadWhenTheOtherTwoAreAbsent() {
        assertEquals("upper", raw(Map.of(UPPER, "upper")).getProperty(KEY));
    }

    @Test
    void aThreeWayCollisionAnswersTheDottedValue() {
        assertEquals("dotted", raw(Map.of(KEY, "dotted", CASE_KEPT, "case kept", UPPER, "upper")).getProperty(KEY));
    }

    @Test
    void aCaseKeptAndUpperCollisionAnswersTheCaseKeptValueAndNamesIt() {
        Map<String, String> environment = Map.of(CASE_KEPT, "case kept", UPPER, "upper");

        HarmonyEnvironmentPropertySource.Match matched = raw(environment).match(KEY).orElseThrow();

        assertEquals(CASE_KEPT, matched.variableName());
        assertEquals("case kept", matched.value());
    }

    @Test
    void anAbsentKeyAnswersNullAndIsNotContained() {
        HarmonyEnvironmentPropertySource source = raw(Map.of("DOMIBUS_SOMETHING_ELSE", "x"));

        assertNull(source.getProperty(KEY));
        assertFalse(source.containsProperty(KEY));
    }

    @Test
    void theRawSourceEnumeratesTheNamesAsTheyAreSet() {
        assertArrayEquals(new String[]{CASE_KEPT}, raw(Map.of(CASE_KEPT, "case kept")).getPropertyNames());
    }

    @Test
    void eachSourceCarriesItsTierAndItsName() {
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(Map.of(), Map.of());
        HarmonyEnvironmentPropertySource defaults = HarmonyEnvironmentPropertySource.defaults(Map.of(), Map.of());

        assertEquals(HarmonyEnvironmentPropertySource.Curated.class, curated.getClass());
        assertEquals(HarmonyEnvironmentPropertySource.CURATED_NAME, curated.getName());
        assertEquals(HarmonyEnvironmentPropertySource.Raw.class, raw(Map.of()).getClass());
        assertEquals(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, raw(Map.of()).getName());
        assertEquals(HarmonyEnvironmentPropertySource.Defaults.class, defaults.getClass());
        assertEquals(HarmonyEnvironmentPropertySource.DEFAULTS_NAME, defaults.getName());
    }

    /**
     * A curated key is served by the curated source alone: the raw source answers null for it
     * under every spelling, carrier included, and enumerates neither the key nor its carrier,
     * while the HARMONY variable itself stays an environment name as set.
     */
    @Test
    void aCuratedKeyAnswersFromTheCuratedSourceAndNeverFromTheRawOne() {
        Map<String, String> environment = Map.of("HARMONY_UI_TITLE", "Harmony", UPPER, "Harmony");
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(environment, Map.of(KEY, TITLE_FED));
        HarmonyEnvironmentPropertySource.Raw raw = HarmonyEnvironmentPropertySource.raw(environment, Set.of(KEY), Set.of());

        assertEquals("Harmony", curated.getProperty(KEY));
        assertTrue(curated.containsProperty(KEY));
        assertArrayEquals(new String[]{KEY}, curated.getPropertyNames());
        for (String spelling : List.of(KEY, CASE_KEPT, UPPER)) {
            assertNull(raw.getProperty(spelling), spelling);
            assertFalse(raw.containsProperty(spelling), spelling);
        }
        assertTrue(raw.match(KEY).isEmpty());
        assertArrayEquals(new String[]{"HARMONY_UI_TITLE"}, raw.getPropertyNames());
    }

    @Test
    void aDefaultKeyIsServedBelowTheStoreOnly() {
        Map<String, String> environment = Map.of("HARMONY_UI_TITLE", "a default", UPPER, "a default", "DOMIBUS_OTHER_KEY", "raw");
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(environment, Map.of());
        HarmonyEnvironmentPropertySource.Raw raw = HarmonyEnvironmentPropertySource.raw(environment, Set.of(KEY), Set.of());
        HarmonyEnvironmentPropertySource defaults = HarmonyEnvironmentPropertySource.defaults(environment, Map.of(KEY, TITLE_DEFAULT));

        for (String spelling : List.of(KEY, CASE_KEPT, UPPER)) {
            assertNull(curated.getProperty(spelling), spelling);
            assertNull(raw.getProperty(spelling), spelling);
            assertFalse(raw.containsProperty(spelling), spelling);
        }
        assertEquals("a default", defaults.getProperty(KEY));
        assertTrue(defaults.containsProperty(KEY));
        assertEquals("raw", raw.getProperty("domibus.other.key"));
        assertNull(defaults.getProperty("domibus.other.key"));
        assertEquals(Set.of("HARMONY_UI_TITLE", "DOMIBUS_OTHER_KEY"), Set.of(raw.getPropertyNames()));
        assertArrayEquals(new String[]{KEY}, defaults.getPropertyNames());
        // a default whose carrier the bootstrap did not publish is no feed
        HarmonyEnvironmentPropertySource unpublished = HarmonyEnvironmentPropertySource.defaults(Map.of(), Map.of(KEY, TITLE_DEFAULT));
        assertNull(unpublished.getProperty(KEY));
        assertFalse(unpublished.containsProperty(KEY));
        assertArrayEquals(new String[0], unpublished.getPropertyNames());
    }

    /**
     * A key resolve recorded a feed for is never read raw for that key, whatever spelling the
     * environment carries and whether or not the feed's surface is present: the exclusion is by
     * key, in this one place, so the raw source serves nothing curated.
     * The carrier is transport and is neither read back by its own name nor enumerated.
     */
    @Test
    void aRawSpellingOfACuratedKeyIsNeverServed() {
        Map<String, String> environment = Map.of(KEY, "dotted", CASE_KEPT, "case kept", UPPER, "upper");
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(environment, Map.of(KEY, TITLE_FED));
        HarmonyEnvironmentPropertySource.Raw raw = HarmonyEnvironmentPropertySource.raw(environment, Set.of(KEY), Set.of());

        // the feed's surface is absent: the curated source serves nothing
        assertNull(curated.getProperty(KEY));
        assertFalse(curated.containsProperty(KEY));
        assertArrayEquals(new String[0], curated.getPropertyNames());
        assertNull(raw.getProperty(KEY));
        assertFalse(raw.containsProperty(KEY));
        assertTrue(raw.match(KEY).isEmpty());
        assertNull(raw.getProperty(UPPER));
        assertFalse(raw.containsProperty(UPPER));
        // the dotted and case-kept spellings are environment names as set, the carrier is not
        assertEquals(Set.of(KEY, CASE_KEPT), Set.of(raw.getPropertyNames()));
    }

    @Test
    void aNativeKeyEnumeratesFromTheRawSourceUnderItsKey() {
        HarmonyEnvironmentPropertySource.Raw raw = HarmonyEnvironmentPropertySource.raw(
                Map.of("DOMIBUS_ONLY_RAW", "x", KEY, "dotted"), Set.of(), Set.of("domibus.only.raw", KEY));

        assertEquals("x", raw.getProperty("domibus.only.raw"));
        assertTrue(raw.containsProperty("domibus.only.raw"));
        // the key joins the names as set, once
        String[] names = raw.getPropertyNames();
        assertEquals(3, names.length);
        assertEquals(Set.of("DOMIBUS_ONLY_RAW", KEY, "domibus.only.raw"), Set.of(names));
    }

    @Test
    void aCompanionFedKeyIsServedByTheCuratedSourceAndReadOnce() throws IOException {
        Path secret = secretFile("p@ss word\n");
        Map<String, String> environment = new HashMap<>(Map.of(COMPANION, secret.toString()));
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(environment, Map.of(PASSWORD_KEY, COMPANION_FED));

        assertTrue(curated.containsProperty(PASSWORD_KEY));
        assertEquals("p@ss word", curated.getProperty(PASSWORD_KEY));
        // the file is opened on the first ask only: a later change to it is not seen by this instance
        Files.writeString(secret, "changed", StandardCharsets.UTF_8);
        assertEquals("p@ss word", curated.getProperty(PASSWORD_KEY));
        // the value never enters the environment, and the enumeration names the key, never the companion
        assertEquals(Map.of(COMPANION, secret.toString()), environment);
        assertArrayEquals(new String[]{PASSWORD_KEY}, curated.getPropertyNames());
    }

    @Test
    void aCompanionAbsentFromTheEnvironmentIsNoFeed() {
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(
                Map.of("HARMONY_DB_PASSWORD", "typed"), Map.of(PASSWORD_KEY, COMPANION_FED));

        assertNull(curated.getProperty(PASSWORD_KEY));
        assertFalse(curated.containsProperty(PASSWORD_KEY));
        assertArrayEquals(new String[0], curated.getPropertyNames());
    }

    /** A file of terminators alone is a present, empty password, so a blank companion selects the empty string. */
    @Test
    void aCompanionNamingAFileOfTerminatorsAloneServesTheEmptyString() throws IOException {
        Path secret = secretFile("\n\n");
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(
                Map.of(COMPANION, secret.toString()), Map.of(PASSWORD_KEY, COMPANION_FED));

        assertEquals("", curated.getProperty(PASSWORD_KEY));
        assertTrue(curated.containsProperty(PASSWORD_KEY));
    }

    @Test
    void anUnreadablePointerRefusesAtTheReadAndNotAtEnumeration() {
        Path missing = tempDir.resolve("missing.password");
        HarmonyEnvironmentPropertySource curated = HarmonyEnvironmentPropertySource.curated(
                Map.of(COMPANION, missing.toString()), Map.of(PASSWORD_KEY, COMPANION_FED));

        // enumeration and presence open nothing
        assertArrayEquals(new String[]{PASSWORD_KEY}, curated.getPropertyNames());
        assertTrue(curated.containsProperty(PASSWORD_KEY));

        IllegalStateException refusal = assertThrows(IllegalStateException.class, () -> curated.getProperty(PASSWORD_KEY));

        assertTrue(refusal.getMessage().contains(COMPANION));
        assertTrue(refusal.getMessage().contains("cannot be read"));
    }

    @Test
    void theRawAndDefaultSourcesOpenNoFile() {
        // a pointer nothing could read: the other two sources neither serve the key nor touch the file
        Map<String, String> environment = Map.of(COMPANION, tempDir.resolve("never.read").toString());
        HarmonyEnvironmentPropertySource.Raw raw = raw(environment);
        HarmonyEnvironmentPropertySource defaults = HarmonyEnvironmentPropertySource.defaults(environment,
                Map.of(PASSWORD_KEY, new Publication("HARMONY_DB_PASSWORD", Channel.DEFAULT, "", "HARMONY_DB_PASSWORD")));

        assertNull(raw.getProperty(PASSWORD_KEY));
        assertFalse(raw.containsProperty(PASSWORD_KEY));
        assertArrayEquals(new String[]{COMPANION}, raw.getPropertyNames());
        assertNull(defaults.getProperty(PASSWORD_KEY));
        assertFalse(defaults.containsProperty(PASSWORD_KEY));
    }
}
