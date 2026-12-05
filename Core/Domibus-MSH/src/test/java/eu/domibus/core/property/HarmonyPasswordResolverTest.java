package eu.domibus.core.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.core.property.HarmonyResolvedValue.Tier;
import eu.domibus.core.property.env.HarmonyEnvironmentPropertySource;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyEnvironmentNames;
import eu.domibus.core.property.store.HarmonyStoredPropertySource;
import eu.domibus.core.property.vault.DomibusVaultPropertyProvider;
import eu.domibus.core.property.vault.PropertyVaultHelper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

@ExtendWith(MockitoExtension.class)
class HarmonyPasswordResolverTest {

    private static final String DECLARATIVE_SOURCE_NAME = "domibusProperties";
    private static final String OPAQUE_SOURCE_NAME = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;

    @Mock
    private GlobalPropertyMetadataManager globalPropertyMetadataManager;
    @Mock
    private PropertyProviderHelper propertyProviderHelper;
    @Mock
    private PropertyVaultHelper propertyVaultHelper;
    @Mock
    private DomibusVaultPropertyProvider domibusVaultPropertyProvider;

    private StandardEnvironment environment;
    private HarmonyPasswordResolver resolution;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        environment = new StandardEnvironment();
        MutablePropertySources sources = environment.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);

        resolution = new HarmonyPasswordResolver(environment);
    }

    @Test
    void declarativeSource_valueWithoutPlaceholder_returnsLiteral() {
        declarative(Map.of("domibus.a.password", "plainSecret123"));

        assertEquals(HarmonyResolvedValue.other("plainSecret123"), resolution.resolve("domibus.a.password"));
    }

    /**
     * A properties-file password is literal like every other: whatever looks like a reference, an
     * expression or a malformed placeholder is returned as written, and a key the bag also holds
     * under the referenced name is never read in its place.
     */
    @ParameterizedTest(name = "declarative value [{0}] returned unchanged")
    @ValueSource(strings = {
        "${domibus.b.password}",
        "${domibus.not.registered}",
        "${java.home}",
        "${domibus.a.password}",
        "${${inner}/b}",
        "${k:-fallback}",
        "${k:fallback}",
        "${with-dash}",
        "${}",
        "${unterminated",
        "#{T(java.lang.Runtime).getRuntime()}",
        "MyP$$w0rd$tail",
        "abc#def#xyz"})
    void declarativeSource_returnsItsValueUnchanged(String declaredValue) {
        declarative(Map.of(
            "domibus.a.password", declaredValue,
            "domibus.b.password", "must-not-be-read"));

        assertEquals(HarmonyResolvedValue.other(declaredValue), resolution.resolve("domibus.a.password"));
    }

    @Test
    void opaqueSource_placeholderLikeValueReturnedAsLiteral() {
        opaque(Map.of(
            "domibus.a.password", "${domibus.b.password}",
            "domibus.b.password", "should-not-be-read"));

        assertEquals(HarmonyResolvedValue.other("${domibus.b.password}"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void opaqueSource_valueContainingDollarBraceMidString_returnedLiteral() {
        opaque(Map.of("domibus.a.password", "pre${foo}suf"));

        assertEquals(HarmonyResolvedValue.other("pre${foo}suf"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void opaqueSource_valueContainingSpelHash_returnedLiteral() {
        opaque(Map.of("domibus.a.password", "Pw1!#{spel}${unresolved}:=<>&|"));

        assertEquals(HarmonyResolvedValue.other("Pw1!#{spel}${unresolved}:=<>&|"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void storedRow_metacharacterValueReturnedByteForByte() {
        // A password applied through the admin console is a store row. It is operator input, not a
        // file default: served byte-for-byte on every node.
        stored(Map.of("domibus.a.password", "pre${foo}#{spel}suf"));

        assertEquals(HarmonyResolvedValue.other("pre${foo}#{spel}suf"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void storedRow_grammarMatchingLiteralIsNeverResolved() {
        // A console-typed password that happens to look like a placeholder must stay a literal:
        // resolving it would leak another property's value into the password use.
        stored(Map.of("domibus.a.password", "${domibus.b.password}"));
        declarative(Map.of("domibus.b.password", "must-not-leak"));

        assertEquals(HarmonyResolvedValue.other("${domibus.b.password}"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void opaqueTakesPrecedenceOverDeclarative_returnedLiteralFromOpaque() {
        // Same key present in both sources, opaque wins (first in iteration) and value is literal.
        declarative(Map.of("domibus.a.password", "declarative-default"));
        opaque(Map.of("domibus.a.password", "${literal-from-env}"));

        assertEquals(HarmonyResolvedValue.other("${literal-from-env}"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void missingProperty_returnsNull() {
        // No source configured with the key.
        assertNull(resolution.resolve("domibus.missing.password"));
    }

    @Test
    void nonPasswordType_delegatesToStandardResolution_placeholdersResolved() {
        // The spy proves the password home is never consulted for a non-password read, beside the
        // expansion only the standard resolution performs.
        declarative(Map.of(
            "domibus.config.file", "${domibus.config.dir}/config.xml",
            "domibus.config.dir", "/etc/harmony-ap"));
        metadata("domibus.config.file", DomibusPropertyMetadata.Type.STRING);
        HarmonyPasswordResolver resolutionSpy = spy(resolution);

        assertEquals("/etc/harmony-ap/config.xml",
            retrieveManager(resolutionSpy).getInternalProperty("domibus.config.file"));
        verify(resolutionSpy, never()).resolve(anyString());
    }

    @Test
    void passwordType_routesThroughTheChannelAwareResolution() {
        // the retrieval manager's gate, driven through its real public entry: a PASSWORD read must
        // reach this resolution home (delegation proven on the spy) and serve an opaque value
        // byte-for-byte instead of the standard recursive expansion
        opaque(Map.of("domibus.a.password", "pre${foo}suf"));
        metadata("domibus.a.password", DomibusPropertyMetadata.Type.PASSWORD);
        HarmonyPasswordResolver resolutionSpy = spy(resolution);

        assertEquals("pre${foo}suf",
            retrieveManager(resolutionSpy).getInternalProperty("domibus.a.password"));
        verify(resolutionSpy).resolve("domibus.a.password");
    }

    @Test
    void opaqueSource_operatorPasswordWithDollarChars_returnedLiteral() {
        opaque(Map.of("domibus.a.password", "MyP$$w0rd$tail"));

        assertEquals(HarmonyResolvedValue.other("MyP$$w0rd$tail"), resolution.resolve("domibus.a.password"));
    }

    @Test
    void curatedOpaqueLiteralCarriesItsTierWithoutInterpretingMarkers() {
        curated(Map.of("domibus.a.password", "ENC(${literal})"));
        assertEquals(new HarmonyResolvedValue("ENC(${literal})", Tier.CURATED), resolution.resolve("domibus.a.password"));
    }

    @Test
    void aRawSpellingOfAnUnpublishedKeyIsOtherEvenFromTheEnvironmentSource() {
        // the raw source serves a key no index names: it carries no curated tier, so an envelope
        // under it is the deployment's to open
        environment.getPropertySources().addFirst(HarmonyEnvironmentPropertySource.raw(
                Map.of("DOMIBUS_RAW_PASSWORD", "ENC(raw)"), Set.of(), Set.of()));
        assertEquals(HarmonyResolvedValue.other("ENC(raw)"), resolution.resolve("domibus.raw.password"));
    }

    @Test
    void aCompanionServedValueIsCuratedAndLiteral() throws IOException {
        // the operator delivered the password as a file: the curated tier above the store opens it
        // through the companion the index names, so the value is curated and its markers stay literal
        Path secret = tempDir.resolve("a.password");
        Files.writeString(secret, "ENC(${literal})", StandardCharsets.UTF_8);
        HarmonyProvenance provenance = HarmonyProvenance.fromIndexes(
                HarmonyProvenance.parseIndexes(Map.of(HarmonyProvenance.OPERATOR_INDEX, "HARMONY_A_PASSWORD_FILE:domibus.a.password")),
                Map.of("HARMONY_A_PASSWORD_FILE", secret.toString()), Map.of());
        environment.getPropertySources().addFirst(provenance.curatedSource());
        resolution = new HarmonyPasswordResolver(environment);

        assertEquals(new HarmonyResolvedValue("ENC(${literal})", Tier.CURATED), resolution.resolve("domibus.a.password"));
    }

    @Test
    void storeEnvelopeAndDeclarativeEnvelopeRemainOther() {
        stored(Map.of("domibus.a.password", "ENC(stored)"));
        declarative(Map.of("domibus.b.password", "ENC(file)"));
        assertEquals(HarmonyResolvedValue.other("ENC(stored)"), resolution.resolve("domibus.a.password"));
        assertEquals(HarmonyResolvedValue.other("ENC(file)"), resolution.resolve("domibus.b.password"));
    }

    /**
     * Adds Harmony's curated source carrying the given keys as feeds the bootstrap settled, each
     * value published under the key's carrier beside its HARMONY variable, so the value is served
     * from the curated tier.
     */
    private void curated(Map<String, String> entries) {
        Map<String, String> published = new HashMap<>();
        Map<String, HarmonyProvenance.Publication> feeds = new HashMap<>();
        entries.forEach((key, value) -> {
            String variable = "HARMONY_" + HarmonyEnvironmentNames.publishedName(key);
            published.put(variable, value);
            published.put(HarmonyEnvironmentNames.publishedName(key), value);
            feeds.put(key, new HarmonyProvenance.Publication(variable, HarmonyProvenance.Channel.OPERATOR, "", variable));
        });
        environment.getPropertySources().addFirst(HarmonyEnvironmentPropertySource.curated(published, feeds));
    }

    /**
     * Adds a declarative source (PropertiesPropertySource) to the environment with lowest
     * precedence via {@code addLast}. Mirrors the way classpath-bundled defaults sit below
     * environment variables in a real Spring setup.
     */
    private void declarative(Map<String, String> entries) {
        Properties props = new Properties();
        entries.forEach(props::setProperty);
        environment.getPropertySources().addLast(new PropertiesPropertySource(DECLARATIVE_SOURCE_NAME, props));
    }

    /**
     * Adds an opaque source (SystemEnvironmentPropertySource) with highest precedence via
     * {@code addFirst}. Mirrors env vars / system properties overriding file-based defaults in
     * a real Spring setup.
     */
    private void opaque(Map<String, String> entries) {
        Map<String, Object> envMap = new HashMap<>(entries);
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(OPAQUE_SOURCE_NAME, envMap));
    }

    /**
     * Adds the configuration store with highest precedence: what the operator typed in the admin
     * console.
     */
    private void stored(Map<String, String> entries) {
        Map<String, HarmonyStoredPropertySource.StoredRow> rows = new HashMap<>();
        entries.forEach((key, value) -> rows.put(key,
                new HarmonyStoredPropertySource.StoredRow(HarmonyPropertyScope.GLOBAL_SENTINEL, key, value)));
        HarmonyStoredPropertySource store = new HarmonyStoredPropertySource();
        store.install(new HarmonyStoredPropertySource.Snapshot(new HashMap<>(entries), rows));
        environment.getPropertySources().addFirst(store);
    }

    /**
     * Makes the mocked metadata manager answer a registered global property of the given type,
     * so retrieval-gate tests can drive the manager through its real public entry.
     */
    private void metadata(String propertyName, DomibusPropertyMetadata.Type type) {
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
            .thenReturn(DomibusPropertyMetadata.getGlobalProperty(propertyName, type));
    }

    private PropertyRetrieveManager retrieveManager(HarmonyPasswordResolver passwordResolver) {
        return new PropertyRetrieveManager(
            environment,
            globalPropertyMetadataManager,
            propertyProviderHelper,
            propertyVaultHelper,
            domibusVaultPropertyProvider,
            passwordResolver);
    }
}
