package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.property.*;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.rest.validators.DomibusPropertyValueValidator;
import eu.domibus.core.rest.validators.FieldBlacklistValidator;
import mockit.*;
import org.apache.commons.collections.map.HashedMap;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.property.DomibusPropertyResourceHelperImpl.ACCEPTED_CHARACTERS_IN_PROPERTY_NAMES;

@ExtendWith(MockitoExtension.class)
public class DomibusPropertyResourceHelperImplTest {

    DomibusPropertyResourceHelperImpl configurationPropertyResourceHelper;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    private AuthUtils authUtils;

    @Mock
    @Injectable
    protected DomibusTaskExecutor domainTaskExecutor;

    @Captor
    ArgumentCaptor argCaptor;

    @Injectable
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Injectable
    DomibusPropertyValueValidator domibusPropertyValueValidator;

    @Injectable
    private FieldBlacklistValidator propertyNameBlacklistValidator;

    @Injectable
    HarmonyPropertyStore harmonyPropertyStore;

    @Injectable
    HarmonyStoredChoiceWriter storedChoiceWriter;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    PropertyProviderHelper propertyProviderHelper;

    @Injectable
    HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    Map<String, DomibusPropertyMetadata> props1, props2, allProps;
    List<DomibusPropertyMetadata> propertiesMetadataList;

    /**
     * Builds a real {@link HarmonyProvenance} from real class indexes carrying their keys, so the
     * lock computation is exercised end to end rather than over a stubbed boolean.
     */
    private HarmonyProvenance provenance(String operatorIndex, String derivedIndex, String legacyIndex,
                                         String defaultIndex, Map<String, String> environment) {
        return HarmonyProvenance.fromIndexes(HarmonyProvenance.parseIndexes(Map.of(
                        HarmonyProvenance.OPERATOR_INDEX, operatorIndex, HarmonyProvenance.DERIVED_INDEX, derivedIndex,
                        HarmonyProvenance.LEGACY_INDEX, legacyIndex, HarmonyProvenance.DEFAULT_INDEX, defaultIndex)),
                environment, Map.of());
    }

    /**
     * The helper under test wired to a real provenance and the real scope rule over the mocked
     * helper and metadata manager (single tenancy by the mock's default), everything else the
     * class-level mocks.
     */
    private DomibusPropertyResourceHelperImpl helperWith(HarmonyProvenance provenance) {
        return new DomibusPropertyResourceHelperImpl(domibusPropertyProvider, authUtils, domainTaskExecutor,
                globalPropertyMetadataManager, domibusPropertyValueValidator, propertyNameBlacklistValidator,
                new HarmonyConfigurationLockResolver(
                        new HarmonyPropertyScope(propertyProviderHelper, globalPropertyMetadataManager),
                        provenance, harmonyTlsResourceAuthority),
                harmonyPropertyStore, storedChoiceWriter, domainContextProvider);
    }

    /** A registered, writable password of the default domain, the shape of the store passwords. */
    private void registeredPassword(String name) {
        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(name);
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata(name);
            result = new DomibusPropertyMetadata(name, DomibusPropertyMetadata.Type.PASSWORD, true,
                    DomibusPropertyMetadata.Usage.DOMAIN, false, true);
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_PROPERTIES_PASSWORD_VIEW_ALLOW);
            result = true;
            minTimes = 0;
        }};
    }

    @BeforeEach
    public void setUp() {
        configurationPropertyResourceHelper = helperWith(provenance("", "", "", "", Map.of()));
        props1 = Arrays.stream(new DomibusPropertyMetadata[]{
                new DomibusPropertyMetadata(DOMIBUS_UI_TITLE_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN, DomibusPropertyMetadata.Usage.DOMAIN, false),
                new DomibusPropertyMetadata(DOMIBUS_PLUGIN_PASSWORD_POLICY_PATTERN, DomibusPropertyMetadata.Usage.DOMAIN, true),
        }).collect(Collectors.toMap(x -> x.getName(), x -> x));

        props2 = Arrays.stream(new DomibusPropertyMetadata[]{
                new DomibusPropertyMetadata(DOMIBUS_UI_SUPPORT_TEAM_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_PLUGIN_PASSWORD_POLICY_VALIDATION_MESSAGE, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_PASSWORD_POLICY_PLUGIN_EXPIRATION, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_PASSWORD_POLICY_PLUGIN_DEFAULT_PASSWORD_EXPIRATION, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_PASSWORD_POLICY_PLUGIN_DONT_REUSE_LAST, DomibusPropertyMetadata.Usage.DOMAIN, true),
        }).collect(Collectors.toMap(x -> x.getName(), x -> x));

        allProps = new HashedMap();
        allProps.putAll(props1);
        allProps.putAll(props2);

        propertiesMetadataList = props1.values().stream().collect(Collectors.toList());
    }

    @Test
    public void getAllWritableProperties() {
        String name = "domibus.ui";
        String testValue = "My Domibus value";
        Boolean showDomain = true;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(showDomain);
        filter.setWritable(true);

        List<DomibusProperty> properties = propertiesMetadataList.stream().map(el -> {
            DomibusProperty res = new DomibusProperty();
            res.setMetadata(el);
            res.setValue(testValue);
            return res;
        }).collect(Collectors.toList());

        new Expectations(configurationPropertyResourceHelper) {{
            globalPropertyMetadataManager.getAllProperties();
            result = allProps;
            configurationPropertyResourceHelper.filterProperties(allProps, filter);
            result = propertiesMetadataList;
            configurationPropertyResourceHelper.getPropertyValues(propertiesMetadataList);
            result = properties;
        }};

        filter.setType(testValue);
        List<DomibusProperty> actual = configurationPropertyResourceHelper.getAllProperties(filter);

        Assertions.assertEquals(3, actual.size());
        Assertions.assertEquals(true, actual.stream().anyMatch(el -> el.getMetadata().getName().equals(DOMIBUS_UI_TITLE_NAME)));
        Assertions.assertEquals(testValue, actual.stream().filter(el -> el.getMetadata().getName().equals(DOMIBUS_UI_TITLE_NAME)).findFirst().get().getValue());
    }

    @Test
    public void setPropertyValue() {
        String name = DOMIBUS_UI_TITLE_NAME;
        boolean isDomain = true;
        String value = "propValue";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.validatePropertyWrite(name, value);
        }};

        configurationPropertyResourceHelper.setPropertyValue(name, isDomain, value);

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(name, value);
        }};
    }

    /**
     * The admitted save persists the operator's choice even when the value is what the property
     * already resolves to: a missing row is created, so a later change of the source below cannot
     * silently move the value the operator fixed. Only an identical stored choice is left alone.
     */
    @Test
    public void setPropertyValue_createsTheRowWhenNoChoiceIsStoredAndLeavesAnIdenticalChoiceAlone() {
        String name = DOMIBUS_UI_TITLE_NAME;
        String value = "Harmony";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.validatePropertyWrite(name, value);
            harmonyPropertyStore.storedValue(name);
            returns(Optional.empty(), Optional.of("Harmony"));
        }};

        configurationPropertyResourceHelper.setPropertyValue(name, true, value);
        configurationPropertyResourceHelper.setPropertyValue(name, true, value);

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(name, value);
            times = 1;
            domibusPropertyProvider.setProperty(anyString, anyString);
            times = 0;
        }};
    }

    @Test
    void setPropertyValueError() {
        String name = DOMIBUS_UI_TITLE_NAME;
        boolean isDomain = false;
        String value = "propValue";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.validatePropertyWrite(name, value);
            authUtils.isSuperAdmin();
            result = false;
        }};

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> configurationPropertyResourceHelper.setPropertyValue(name, isDomain, value));

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(name, value);
            times = 0;
        }};
    }

    @Test
    public void setPropertyValueGlobal() throws Exception {
        String name = "some.global.property";
        boolean isDomain = false;
        String value = "propValue";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.validatePropertyWrite(name, value);
            authUtils.isSuperAdmin();
            result = true;
        }};

        configurationPropertyResourceHelper.setPropertyValue(name, isDomain, value);
        mockExecutorSubmitVoid();

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(name, value);
            times = 1;
        }};
    }

    /**
     * A write against a property a declaration governs is refused by the helper itself, before any
     * equality shortcut could turn it into a silent no-op and before the write funnel: the REST
     * layer maps the typed refusal to 409 with the structured lock fields.
     */
    @Test
    public void setPropertyValue_refusesADeclaredPropertyBeforeAnyWrite() {
        String key = "domibus.ui.title.name";
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("HARMONY_UI_TITLE:domibus.ui.title.name", "", "", "",
                Map.of("HARMONY_UI_TITLE", "Harmony", "DOMIBUS_UI_TITLE_NAME", "Harmony")));

        new Expectations(helper) {{
            helper.validatePropertyWrite(key, "Harmony");
        }};

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.setPropertyValue(key, true, "Harmony"));

        Assertions.assertEquals(key, ex.getPropertyName());
        Assertions.assertEquals("OPERATOR", ex.getLockedByChannel());
        Assertions.assertEquals("HARMONY_UI_TITLE", ex.getLockedByVariable());
        Assertions.assertEquals(HarmonyPropertyLockedException.Reason.DECLARED, ex.getReason());
        new Verifications() {{
            storedChoiceWriter.setStoredChoice(anyString, anyString);
            times = 0;
            harmonyPropertyStore.storedValue(anyString);
            times = 0;
        }};
    }

    /**
     * The helper under test over the real scope rule in multitenancy, with the current domain red
     * and a writable GLOBAL_AND_DOMAIN key: the scope of a write is the operation's, the domain
     * for a domain save and none for a global save, never the thread's.
     */
    private DomibusPropertyResourceHelperImpl multiTenantHelperFor(String key, HarmonyProvenance provenance) {
        Domain red = new Domain("red", "Red");
        new Expectations() {{
            propertyProviderHelper.isMultiTenantAware();
            result = true;
            minTimes = 0;
            domainContextProvider.getCurrentDomainSafely();
            result = red;
            minTimes = 0;
            globalPropertyMetadataManager.hasKnownProperty(key);
            result = true;
            minTimes = 0;
            globalPropertyMetadataManager.getPropertyMetadata(key);
            result = new DomibusPropertyMetadata(key, DomibusPropertyMetadata.Type.REGEXP, true,
                    DomibusPropertyMetadata.Usage.GLOBAL_AND_DOMAIN, false);
            minTimes = 0;
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_PROPERTY_LENGTH_MAX);
            result = 1000;
            minTimes = 0;
            authUtils.isSuperAdmin();
            result = true;
            minTimes = 0;
        }};
        return helperWith(provenance);
    }

    /** A password whose store is the connector's is refused as the platform's resource before any write. */
    @Test
    public void setPropertyValue_refusesAPasswordWhoseStoreIsTheConnectorsBeforeAnyWrite() {
        String key = DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD;
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "", Map.of()));

        new Expectations(helper) {{
            helper.validatePropertyWrite(key, "another-key-password");
            harmonyTlsResourceAuthority.platformResourceOf(HarmonyPropertyScope.GLOBAL_SENTINEL, key);
            result = Optional.of("HARMONY_TLS_KEYSTORE_PATH");
        }};

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.setPropertyValue(key, true, "another-key-password"));

        Assertions.assertEquals(HarmonyPropertyLockedException.Reason.PLATFORM_RESOURCE, ex.getReason());
        Assertions.assertEquals("PLATFORM", ex.getLockedByChannel());
        Assertions.assertEquals("HARMONY_TLS_KEYSTORE_PATH", ex.getLockedByVariable());
        new Verifications() {{
            storedChoiceWriter.setStoredChoice(anyString, anyString);
            times = 0;
        }};
    }

    /**
     * A global HARMONY feed governs the global scope alone: the global save of a GLOBAL_AND_DOMAIN
     * key issued from a domain context is refused by it, while the domain save of the same key is
     * admitted beside it, because the domain's own row outranks the global feed there.
     */
    @Test
    public void setPropertyValue_aGlobalFeedRefusesTheGlobalSaveAndAdmitsTheDomainSaveFromADomainContext() {
        // a real GLOBAL_AND_DOMAIN registration, the sanitize pattern
        String key = DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_PATTERN;
        DomibusPropertyResourceHelperImpl helper = multiTenantHelperFor(key, provenance("HARMONY_SANITIZE_PATTERN:" + key,
                "", "", "", Map.of("HARMONY_SANITIZE_PATTERN", ".*", "DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_PATTERN", ".*")));

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.setPropertyValue(key, false, ".*red.*"));
        Assertions.assertEquals("HARMONY_SANITIZE_PATTERN", ex.getLockedByVariable());
        Mockito.verify(domainTaskExecutor, Mockito.never()).submit((Runnable) Mockito.any());

        helper.setPropertyValue(key, true, ".*red.*");

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(key, ".*red.*");
            times = 1;
        }};
    }

    /**
     * A scoped raw spelling governs its domain alone: the domain save is refused naming that
     * spelling, while the global save of the same key is admitted beside it.
     */
    @Test
    public void setPropertyValue_aScopedRawSpellingRefusesTheDomainSaveAndAdmitsTheGlobalSave() {
        String key = DOMIBUS_SECURITY_CACHE_SANITIZE_ENTRIES_PATTERN;
        DomibusPropertyResourceHelperImpl helper = multiTenantHelperFor(key, provenance("", "", "", "",
                Map.of("red_domibus_security_cache_sanitize_entries_pattern", ".*red.*")));

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.setPropertyValue(key, true, ".*other.*"));
        Assertions.assertEquals("RAW", ex.getLockedByChannel());
        Assertions.assertEquals("red_domibus_security_cache_sanitize_entries_pattern", ex.getLockedByVariable());
        new Verifications() {{
            storedChoiceWriter.setStoredChoice(anyString, anyString);
            times = 0;
        }};

        helper.setPropertyValue(key, false, ".*other.*");
        mockExecutorSubmitVoid();

        new Verifications() {{
            storedChoiceWriter.setStoredChoice(key, ".*other.*");
            times = 1;
        }};
    }

    /**
     * A deployment-owned property refuses with its own reason and no feed to name, an equal value
     * included: equality never confers permission, and nothing reaches the writer. The stored row
     * holds the very value written, so a helper that consulted its no-op shortcut before the
     * refusal would answer silently instead of refusing.
     */
    @Test
    public void setPropertyValue_refusesADeploymentOwnedPropertyEvenForAnEqualValue() {
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "", Map.of()));

        new Expectations(helper) {{
            helper.validatePropertyWrite(DOMIBUS_CACHE_LOCATION, "/var/lib/harmony-ap/cache");
            harmonyPropertyStore.storedValue(DOMIBUS_CACHE_LOCATION);
            result = Optional.of("/var/lib/harmony-ap/cache");
            minTimes = 0;
        }};

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.setPropertyValue(DOMIBUS_CACHE_LOCATION, true, "/var/lib/harmony-ap/cache"));

        Assertions.assertEquals(HarmonyPropertyLockedException.Reason.DEPLOYMENT_ONLY, ex.getReason());
        Assertions.assertEquals("DEPLOYMENT_ONLY", ex.getEditRefusedReason());
        Assertions.assertNull(ex.getLockedByChannel());
        new Verifications() {{
            storedChoiceWriter.setStoredChoice(anyString, anyString);
            times = 0;
        }};
    }

    @Test
    public void resetPropertyValue_refusesADeploymentOwnedPropertyBeforeAnyReset() {
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "", Map.of()));

        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(DOMIBUS_CACHE_LOCATION);
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata(DOMIBUS_CACHE_LOCATION);
            result = new DomibusPropertyMetadata(DOMIBUS_CACHE_LOCATION, DomibusPropertyMetadata.Usage.DOMAIN, true);
        }};

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> helper.resetPropertyValue(DOMIBUS_CACHE_LOCATION, true));

        Assertions.assertEquals(HarmonyPropertyLockedException.Reason.DEPLOYMENT_ONLY, ex.getReason());
        new Verifications() {{
            domibusPropertyProvider.resetProperty(anyString);
            times = 0;
        }};
    }

    /**
     * The four store passwords the application holds custody of refuse the generic edit and the
     * reset with the custody refusal, while the other restored password declarations are admitted
     * under the ordinary checks.
     */
    @Test
    public void storePasswordsUnderCustodyRefuseEditAndResetWhileTheOtherPasswordsAreAdmitted() {
        for (String underCustody : new String[]{DOMIBUS_SECURITY_KEYSTORE_PASSWORD, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD,
                DOMIBUS_SECURITY_TLS_TRUSTSTORE_PASSWORD, DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_PASSWORD}) {
            registeredPassword(underCustody);
            HarmonyPropertyCustodyException onReset = Assertions.assertThrows(HarmonyPropertyCustodyException.class,
                    () -> configurationPropertyResourceHelper.resetPropertyValue(underCustody, true));
            Assertions.assertEquals(underCustody, onReset.getPropertyName());
            Assertions.assertThrows(HarmonyPropertyCustodyException.class,
                    () -> configurationPropertyResourceHelper.validatePropertyWrite(underCustody, "secret"));
            new Verifications() {{
                domibusPropertyProvider.resetProperty(underCustody);
                times = 0;
            }};
        }
        for (String admitted : new String[]{DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, DOMIBUS_SECURITY_TLS_KEYSTORE_PASSWORD,
                DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD}) {
            registeredPassword(admitted);
            Assertions.assertDoesNotThrow(() -> configurationPropertyResourceHelper.resetPropertyValue(admitted, true));
            new Verifications() {{
                domibusPropertyProvider.resetProperty(admitted);
                times = 1;
            }};
        }
    }

    @Test
    public void getPropertyValues() {
        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.getProperty(propertiesMetadataList.get(0).getName());
            result = "val1";
        }};

        List<DomibusProperty> actual = configurationPropertyResourceHelper.getPropertyValues(propertiesMetadataList);

        Assertions.assertEquals(3, actual.size());
        Assertions.assertEquals("val1", actual.get(0).getValue());

        new Verifications() {{
            domibusPropertyProvider.getProperty(propertiesMetadataList.get(0).getName());
            domibusPropertyProvider.getProperty(propertiesMetadataList.get(1).getName());
            domibusPropertyProvider.getProperty(propertiesMetadataList.get(2).getName());
        }};
    }

    @Test
    public void getNestedProperties(@Mocked DomibusPropertyMetadata propMeta,
                                    @Mocked DomibusProperty prop1,
                                    @Mocked DomibusProperty prop2,
                                    @Mocked DomibusProperty parentProp) {

        List<String> nestedProps = Arrays.asList("prop1", "prop2");

        new Expectations(configurationPropertyResourceHelper) {{
            propMeta.getName();
            result = "domibus.property.name";
            configurationPropertyResourceHelper.getProperty(propMeta.getName());
            result = parentProp;
            domibusPropertyProvider.getNestedProperties(propMeta.getName());
            result = nestedProps;
            configurationPropertyResourceHelper.getProperty(propMeta.getName() + ".prop1");
            result = prop1;
            configurationPropertyResourceHelper.getProperty(propMeta.getName() + ".prop2");
            result = prop2;
        }};

        List<DomibusProperty> actual = configurationPropertyResourceHelper.getNestedProperties(propMeta);

        Assertions.assertEquals(3, actual.size());
        Assertions.assertEquals(parentProp, actual.get(0));
        Assertions.assertEquals(prop1, actual.get(1));
        Assertions.assertEquals(prop2, actual.get(2));
    }

    @Test
    public void filterProperties() {
        String name = "domibus.ui";
        Boolean showDomain = true;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(showDomain);
        filter.setWritable(true);

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.isMultiTenantAware();
            result = true;
        }};

        List<DomibusPropertyMetadata> actual = configurationPropertyResourceHelper.filterProperties(props1, filter);

        Assertions.assertEquals(1, actual.size());
        Assertions.assertTrue(actual.stream().anyMatch(el -> el.getName().equals(DOMIBUS_UI_TITLE_NAME)));
    }

    @Test
    public void filterPropertiesSingleTenancy() {
        String name = "domibus.ui";
        Boolean showDomain = false;

        DomibusPropertiesFilter filter = new DomibusPropertiesFilter();
        filter.setName(name);
        filter.setShowDomain(showDomain);
        filter.setWritable(true);

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.isMultiTenantAware();
            result = false;
        }};

        List<DomibusPropertyMetadata> actual = configurationPropertyResourceHelper.filterProperties(props1, filter);

        Assertions.assertEquals(1, actual.size());
        Assertions.assertTrue(actual.stream().anyMatch(el -> el.getName().equals(DOMIBUS_UI_TITLE_NAME)));
    }

    @Test
    public void getValueAndCreateProperty(@Mocked DomibusPropertyMetadata propMeta) {
        String propertyValue = "prop value";

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.getProperty(propMeta.getName());
            result = propertyValue;
        }};

        DomibusProperty actual = configurationPropertyResourceHelper.getValueAndCreateProperty(propMeta);

        Assertions.assertNotNull(actual);
        Assertions.assertEquals(propertyValue, actual.getValue());
    }

    @Test
    public void getValueAndCreateProperty_carriesStoreRowPresence() {
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(DOMIBUS_UI_TITLE_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true);

        new Expectations() {{
            domibusPropertyProvider.getProperty(DOMIBUS_UI_TITLE_NAME);
            result = "stored title";
            harmonyPropertyStore.hasRow(DOMIBUS_UI_TITLE_NAME);
            result = true;
        }};

        DomibusProperty actual = configurationPropertyResourceHelper.getValueAndCreateProperty(propMeta);

        // the UI disables Reset when no store row exists, so row presence travels with the property
        Assertions.assertTrue(actual.isHasStoreRow());
    }

    @Test
    public void getValueAndCreateProperty_locksOperatorEnvFedProperty() {
        String key = "domibus.datasource.url";
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(key, DomibusPropertyMetadata.Usage.GLOBAL, true);
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("HARMONY_DB_URL:domibus.datasource.url", "", "", "",
                Map.of("HARMONY_DB_URL", "jdbc:effective", "DOMIBUS_DATASOURCE_URL", "jdbc:effective")));

        new Expectations() {{
            domibusPropertyProvider.getProperty(key);
            result = "jdbc:effective";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertTrue(actual.isLocked());
        Assertions.assertEquals("OPERATOR", actual.getLockedByChannel());
        Assertions.assertEquals("HARMONY_DB_URL", actual.getLockedByVariable());
        Assertions.assertEquals("jdbc:effective", actual.getValue());
    }

    @Test
    public void getValueAndCreateProperty_locksLegacyFedPropertyNamingTheDeprecatedAlias() {
        String key = "domibus.tls.enabled";
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(key, DomibusPropertyMetadata.Usage.GLOBAL, true);
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "SSL_ENABLED:HARMONY_TLS_ENABLED:domibus.tls.enabled", "",
                Map.of("HARMONY_TLS_ENABLED", "true", "DOMIBUS_TLS_ENABLED", "true")));

        new Expectations() {{
            domibusPropertyProvider.getProperty(key);
            result = "true";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertTrue(actual.isLocked());
        Assertions.assertEquals("LEGACY", actual.getLockedByChannel());
        // the message names the deprecated variable the operator set, not the HARMONY_* name
        Assertions.assertEquals("SSL_ENABLED", actual.getLockedByVariable());
    }

    @Test
    public void getValueAndCreateProperty_doesNotLockUnfedProperty() {
        String key = "domibus.datasource.url";
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(key, DomibusPropertyMetadata.Usage.GLOBAL, true);
        // operator-classed, but the variable is absent from the environment: nothing locks it
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("HARMONY_DB_URL:domibus.datasource.url", "", "", "",
                Map.of()));

        new Expectations() {{
            domibusPropertyProvider.getProperty(key);
            result = "jdbc:stored";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertFalse(actual.isLocked());
        Assertions.assertNull(actual.getLockedByChannel());
        Assertions.assertNull(actual.getLockedByVariable());
    }

    /**
     * A deployment-owned property is presented locked with its reason and its permanent
     * restriction, and the real feed is kept beside them when one governs it.
     */
    @Test
    public void getValueAndCreateProperty_marksADeploymentOwnedPropertyWithItsRestriction() {
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(DOMIBUS_CACHE_LOCATION, DomibusPropertyMetadata.Usage.GLOBAL, true);
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("HARMONY_CACHE_DIR:domibus.cache.location", "", "", "",
                Map.of("HARMONY_CACHE_DIR", "/data/cache", "DOMIBUS_CACHE_LOCATION", "/data/cache")));

        new Expectations() {{
            domibusPropertyProvider.getProperty(DOMIBUS_CACHE_LOCATION);
            result = "/data/cache";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertTrue(actual.isLocked());
        Assertions.assertEquals("DEPLOYMENT_ONLY", actual.getLockReason());
        Assertions.assertEquals("DEPLOYMENT_ONLY", actual.getEditRefusedReason());
        Assertions.assertEquals("OPERATOR", actual.getLockedByChannel());
        Assertions.assertEquals("HARMONY_CACHE_DIR", actual.getLockedByVariable());
    }

    /**
     * A password whose store is the one the connector opens is presented governed by the platform's
     * resource, named by the variable that declares the store, whatever feeds the property.
     */
    @Test
    public void getValueAndCreateProperty_locksAPasswordWhoseStoreIsTheConnectors() {
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD,
                DomibusPropertyMetadata.Type.PASSWORD, true, DomibusPropertyMetadata.Usage.DOMAIN, false, true);
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "", Map.of()));

        new Expectations() {{
            domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD);
            result = "secret";
            harmonyTlsResourceAuthority.platformResourceOf(HarmonyPropertyScope.GLOBAL_SENTINEL, DOMIBUS_SECURITY_TLS_PRIVATE_PASSWORD);
            result = Optional.of("HARMONY_TLS_KEYSTORE_PATH");
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertTrue(actual.isLocked());
        Assertions.assertEquals("PLATFORM_RESOURCE", actual.getLockReason());
        Assertions.assertEquals("PLATFORM", actual.getLockedByChannel());
        Assertions.assertEquals("HARMONY_TLS_KEYSTORE_PATH", actual.getLockedByVariable());
        Assertions.assertNull(actual.getEditRefusedReason());
    }

    /** A store password under custody is not locked, and its restriction travels to the page. */
    @Test
    public void getValueAndCreateProperty_marksAStorePasswordUnderCustody() {
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(DOMIBUS_SECURITY_KEYSTORE_PASSWORD,
                DomibusPropertyMetadata.Type.PASSWORD, true, DomibusPropertyMetadata.Usage.DOMAIN, false, true);
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "", Map.of()));

        new Expectations() {{
            domibusPropertyProvider.getProperty(DOMIBUS_SECURITY_KEYSTORE_PASSWORD);
            result = "secret";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertFalse(actual.isLocked());
        Assertions.assertNull(actual.getLockReason());
        Assertions.assertEquals("CUSTODY", actual.getEditRefusedReason());
    }

    @Test
    public void getValueAndCreateProperty_doesNotLockCatalogDefaultProperty() {
        String key = "domibus.pool.max";
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(key, DomibusPropertyMetadata.Usage.GLOBAL, true);
        // a default-class feed (the default index) sits below the store: present, never locks
        DomibusPropertyResourceHelperImpl helper = helperWith(provenance("", "", "", "HARMONY_POOL_MAX:domibus.pool.max",
                Map.of("HARMONY_POOL_MAX", "20", "DOMIBUS_POOL_MAX", "20")));

        new Expectations() {{
            domibusPropertyProvider.getProperty(key);
            result = "20";
        }};

        DomibusProperty actual = helper.getValueAndCreateProperty(propMeta);

        Assertions.assertFalse(actual.isLocked());
    }

    @Test
    public void resetPropertyValue() {
        String name = DOMIBUS_UI_TITLE_NAME;
        boolean isDomain = true;

        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(name);
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata(name);
            result = props1.get(name);
        }};

        configurationPropertyResourceHelper.resetPropertyValue(name, isDomain);

        new Verifications() {{
            domibusPropertyProvider.resetProperty(name);
        }};
    }

    @Test
    public void resetPropertyValueGlobal() throws Exception {
        String name = "some.global.property";
        boolean isDomain = false;

        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(name);
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata(name);
            result = new DomibusPropertyMetadata(name, DomibusPropertyMetadata.Usage.GLOBAL, true);
            authUtils.isAPAdmin();
            result = true;
            authUtils.isSuperAdmin();
            result = true;
        }};

        configurationPropertyResourceHelper.resetPropertyValue(name, isDomain);
        mockExecutorSubmitVoid();

        new Verifications() {{
            domibusPropertyProvider.resetProperty(name);
            times = 1;
        }};
    }

    @Test
    public void getPropertyMetadata(@Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";

        new Expectations(configurationPropertyResourceHelper) {{
            globalPropertyMetadataManager.hasKnownProperty(propertyName);
            result = true;
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            result = propMeta;
        }};

        DomibusPropertyMetadata result = configurationPropertyResourceHelper.getPropertyMetadata(propertyName);
        Assertions.assertEquals(propMeta, result);

        new Verifications() {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        }};
    }

    @Test
    public void getPropertyMetadataComposable(@Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";

        new Expectations(configurationPropertyResourceHelper) {{
            globalPropertyMetadataManager.hasKnownProperty(propertyName);
            result = false;
            globalPropertyMetadataManager.getComposableProperty(propertyName);
            result = propMeta;
        }};

        DomibusPropertyMetadata result = configurationPropertyResourceHelper.getPropertyMetadata(propertyName);
        Assertions.assertEquals(propMeta, result);

        new Verifications() {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            times = 0;
        }};
    }

    @Test
    public void getPropertyMetadataNull(@Mocked DomibusProperty prop, @Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";

        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(propertyName);
            result = false;
            globalPropertyMetadataManager.getComposableProperty(propertyName);
            result = null;
        }};

        DomibusPropertyMetadata result = configurationPropertyResourceHelper.getPropertyMetadata(propertyName);
        Assertions.assertEquals(null, result);

        new Verifications() {{
            globalPropertyMetadataManager.getPropertyMetadata(propertyName);
            times = 0;
        }};
    }

    @Test
    public void validatePropertyName(@Mocked DomibusProperty prop, @Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";

        new Expectations() {{
            propMeta.isComposable();
            result = true;
        }};

        configurationPropertyResourceHelper.validatePropertyName(propMeta, propertyName);

        new Verifications() {{
            propertyNameBlacklistValidator.validate(propertyName, ACCEPTED_CHARACTERS_IN_PROPERTY_NAMES);
        }};
    }

    @Test
    public void validatePropertyNameSkip(@Mocked DomibusProperty prop, @Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";

        new Expectations() {{
            propMeta.isComposable();
            result = false;
        }};

        configurationPropertyResourceHelper.validatePropertyName(propMeta, propertyName);

        new Verifications() {{
            propertyNameBlacklistValidator.validate(propertyName, ACCEPTED_CHARACTERS_IN_PROPERTY_NAMES);
            times = 0;
        }};
    }

    @Test
    public void validatePropertyValue(@Mocked DomibusProperty prop, @Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";
        String propertyValue = "prop value";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.createProperty(propMeta, propertyValue, propertyValue);
            result = prop;
        }};

        configurationPropertyResourceHelper.validatePropertyValue(propertyValue, propMeta);

        new Verifications() {{
            domibusPropertyValueValidator.validate(prop);
        }};
    }

    @Test
    void validatePropertyLengthNotOK() {
        String propertyName = "propName";
        String propertyValue = "value too long";
        int maxLength = 10;

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_PROPERTY_LENGTH_MAX);
            result = maxLength;
        }};

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue));
    }

    @Test
    public void validatePropertyLengthOK() {
        String propertyName = "propName";
        String propertyValue = "short val";
        int maxLength = 10;

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_PROPERTY_LENGTH_MAX);
            result = maxLength;
        }};

        configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue);
    }

    @Test
    public void validatePropertyLengthItself() {
        String propertyName = DOMIBUS_PROPERTY_LENGTH_MAX;
        String propertyValue = "prop value 1";

        configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue);
    }

    @Test
    public void validatePropertyLengthNegativeLength() {
        String propertyName = "propName";
        String propertyValue = "prop value 1";

        new Expectations(configurationPropertyResourceHelper) {{
            domibusPropertyProvider.getIntegerProperty(DOMIBUS_PROPERTY_LENGTH_MAX);
            result = 0;
        }};

        configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue);
    }

    @Test
    public void validateProperty(@Mocked DomibusProperty prop, @Mocked DomibusPropertyMetadata propMeta) {
        String propertyName = "propName";
        String propertyValue = "prop value";

        new Expectations(configurationPropertyResourceHelper) {{
            configurationPropertyResourceHelper.getPropertyMetadata(propertyName);
            result = propMeta;
            configurationPropertyResourceHelper.validatePropertyMetadata(propertyName, propMeta);
            configurationPropertyResourceHelper.validatePropertyName(propMeta, propertyName);
            configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue);
            configurationPropertyResourceHelper.validatePropertyValue(propertyValue, propMeta);
        }};

        configurationPropertyResourceHelper.validatePropertyWrite(propertyName, propertyValue);

        new Verifications() {{
            configurationPropertyResourceHelper.validatePropertyMetadata(propertyName, propMeta);
            configurationPropertyResourceHelper.validatePropertyName(propMeta, propertyName);
            configurationPropertyResourceHelper.validatePropertyLength(propertyName, propertyValue);
            configurationPropertyResourceHelper.validatePropertyValue(propertyValue, propMeta);
            configurationPropertyResourceHelper.validateNumericPropertyMinAndMaxValue(propertyValue, propMeta);
        }};
    }

    @Test
    void validatePropertyMetadataNotWritable(@Mocked DomibusPropertyMetadata prop) {
        String propertyName = "propName";

        new Expectations(configurationPropertyResourceHelper) {{
            prop.isWritable();
            result = false;
        }};

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> configurationPropertyResourceHelper.validatePropertyMetadata(propertyName, prop));
    }

    @Test
    void validatePropertyMetadataComposable(@Mocked DomibusPropertyMetadata prop) {
        String propertyName = "propName";

        new Expectations(configurationPropertyResourceHelper) {{
            prop.isWritable();
            result = true;

            prop.getName();
            result = propertyName;

            prop.isComposable();
            result = true;
        }};

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> configurationPropertyResourceHelper.validatePropertyMetadata(propertyName, prop));
    }

    @Test
    void validatePropertyMetadataNotExistent() {
        String propertyName = "propName";

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> configurationPropertyResourceHelper.validatePropertyMetadata(propertyName, null));
    }

    @Test
    void getPropertyUnknown() {
        String propName = "some.unknown.property";
        new Expectations() {{
            globalPropertyMetadataManager.hasKnownProperty(propName);
            result = false;
        }};

        Assertions.assertThrows(DomibusPropertyException.class, () -> configurationPropertyResourceHelper.getProperty(propName));
    }

    @Test
    public void initSortMap() {
        configurationPropertyResourceHelper.initSortMap();

        Assertions.assertEquals(configurationPropertyResourceHelper.sortingComparatorsMap.size(), 8);
        Assertions.assertTrue(configurationPropertyResourceHelper.sortingComparatorsMap.containsKey(new DomibusPropertyResourceHelperImpl.SortMapKey("name", true)));
        Assertions.assertTrue(configurationPropertyResourceHelper.sortingComparatorsMap.containsKey(new DomibusPropertyResourceHelperImpl.SortMapKey("type", true)));
        Assertions.assertTrue(configurationPropertyResourceHelper.sortingComparatorsMap.containsKey(new DomibusPropertyResourceHelperImpl.SortMapKey("module", true)));
        Assertions.assertTrue(configurationPropertyResourceHelper.sortingComparatorsMap.containsKey(new DomibusPropertyResourceHelperImpl.SortMapKey("usageText", true)));
    }

    private <T> T mockExecutorSubmit() throws Exception {
        Mockito.verify(domainTaskExecutor).submit((Callable) argCaptor.capture());
        Callable<T> callable = (Callable<T>) argCaptor.getValue();
        return callable.call();
    }

    private void mockExecutorSubmitVoid() {
        Mockito.verify(domainTaskExecutor).submit((Runnable) argCaptor.capture());
        Runnable runnable = (Runnable) argCaptor.getValue();
        runnable.run();
    }


    @Test
    public void validatePositiveDecimalMaxValue(@Injectable DomibusPropertyMetadata propMeta) {
        String propValue = "2147483647.99";
        try {
            configurationPropertyResourceHelper.validatePositiveDecimalMaxValue(propValue, propMeta);
        } catch (DomibusPropertyException ex) {
            Assertions.assertEquals(ex.getMessage(), "Invalid property value. The value [2147483647.99] is greater than the maximum decimal value allowed");
        }
    }

    @Test
    public void validatePositiveIntegerMaxValue(@Injectable DomibusPropertyMetadata propMeta) {
        String propValue = "2147483649";
        try {
            configurationPropertyResourceHelper.validatePositiveIntegerMaxValue(propValue, propMeta);
        } catch (DomibusPropertyException ex) {
            Assertions.assertEquals(ex.getMessage(), "Invalid property value. The value [2147483649] is greater than the maximum integer value allowed");
        }
    }

    @Test
    public void validateNumericPropertyValueRange(@Injectable DomibusPropertyMetadata propMeta) {
        String propValue = "-9223372036854775809";

        try {
            configurationPropertyResourceHelper.validateNumericPropertyValueRange(propValue, propMeta);
        } catch (DomibusPropertyException ex) {
            Assertions.assertEquals(ex.getMessage(), "Invalid property value. The value [-9223372036854775809] is not in the long value range");
        }
    }
}
