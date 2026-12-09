package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyChangeNotifier;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.HarmonyPropertyChangeException;
import eu.domibus.api.property.HarmonyPropertyChangeException.Outcome;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyPropertyStore.StoredChange;
import eu.domibus.plugin.property.PluginPropertyChangeListener;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PropertyChangeManagerTest {

    @InjectMocks
    @Spy
    PropertyChangeManager propertyChangeManager;

    @Mock
    GlobalPropertyMetadataManager globalPropertyMetadataManager;

    @Mock
    PropertyRetrieveManager propertyRetrieveManager;

    @Mock
    PropertyProviderHelper propertyProviderHelper;

    @Mock
    DomibusPropertyChangeNotifier propertyChangeNotifier;

    @Mock
    DomibusLocalCacheService domibusLocalCacheService;

    @Mock
    HarmonyPropertyStore harmonyPropertyStore;

    @Mock
    HarmonyConfigurationLockResolver harmonyConfigurationLockResolver;

    @Mock
    HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    Map<String, DomibusPropertyMetadata> props;
    String domainCode = "domain1";
    Domain domain = new Domain(domainCode, "DomainName1");

    private String propertyName = "domibus.property.name";
    private String propertyValue = "domibus.property.value";

    @BeforeEach
    public void setUp() {
        props = Arrays.stream(new DomibusPropertyMetadata[]{
                new DomibusPropertyMetadata(DOMIBUS_UI_TITLE_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_UI_SUPPORT_TEAM_NAME, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_UI_SUPPORT_TEAM_EMAIL, DomibusPropertyMetadata.Usage.DOMAIN, true),
                new DomibusPropertyMetadata(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN, DomibusPropertyMetadata.Usage.DOMAIN, false),
                DomibusPropertyMetadata.getGlobalProperty(DOMIBUS_MAIL_SMTP_PORT),
        }).collect(Collectors.toMap(DomibusPropertyMetadata::getName, x -> x));
    }

    @Test
    public void setPropertyValue() {
        String propValue = "propValue";
        String propertyName = DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN;
        DomibusPropertyMetadata propMeta = props.get(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN);
        String oldValue = "old_value";

        StoredChange change = new StoredChange(true, oldValue, propValue);

        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName))
                .thenReturn(props.get(DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN));

        doReturn(change)
                .when(propertyChangeManager).saveInFileOrExternalRepository(
                        any(),
                        anyString(),
                        anyString());

        propertyChangeManager.setPropertyValue(domain, propertyName, propValue, true);

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(domain, propertyName);
        verify(propertyChangeManager).doSetPropertyValue(domain, propMeta, propertyName, propValue);
        verify(propertyChangeManager).signalPropertyValueChanged(domain, propertyName, propValue, true, propMeta, change);
        // the old effective value is never read for a revert: the store's own change is what a compensation uses
        verify(propertyRetrieveManager, never()).getInternalProperty(domain, propertyName);
    }

    @Test
    public void setPropertyValue_refusesLoudlyWhenAnEnvironmentFeedGovernsTheProperty() {
        doThrow(new HarmonyPropertyLockedException(propertyName, "OPERATOR", "HARMONY_PROPERTY_NAME", Reason.DECLARED, null))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(domain, propertyName);

        HarmonyPropertyLockedException ex = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.setPropertyValue(domain, propertyName, propertyValue, true));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(domain, propertyName);
        // the refusal runs before any state is touched
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(propertyChangeNotifier, never()).signalPropertyValueChanged(anyString(), anyString(), anyString(), anyBoolean());
        // the plugin-facing property service propagates DomibusPropertyException to plugin code, so
        // the typed refusal must remain one for that route to stay loud without a new contract
        Assertions.assertInstanceOf(DomibusPropertyException.class, ex);
    }

    @Test
    public void resetPropertyValue_refusesLoudlyWhenAnEnvironmentFeedGovernsTheProperty() {
        doThrow(new HarmonyPropertyLockedException(propertyName, "RAW", "DOMIBUS_PROPERTY_NAME", Reason.DECLARED, null))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(domain, propertyName);

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.resetPropertyValue(domain, propertyName, true));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(domain, propertyName);
        verify(harmonyPropertyStore, never()).deleteRow(any(), anyString());
        verify(propertyChangeNotifier, never()).signalPropertyValueChanged(anyString(), anyString(), anyString(), anyBoolean());
    }

    /**
     * A deployment-owned property's refusal reaches the caller before any stored change.
     */
    @Test
    public void setPropertyValue_refusesADeploymentOwnedPropertyWithoutAnyFeed() {
        doThrow(new HarmonyPropertyLockedException(DOMIBUS_CACHE_LOCATION, null, null, Reason.DEPLOYMENT_ONLY, "DEPLOYMENT_ONLY"))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(domain, DOMIBUS_CACHE_LOCATION);

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.setPropertyValue(domain, DOMIBUS_CACHE_LOCATION, "/elsewhere", true));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(domain, DOMIBUS_CACHE_LOCATION);
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(propertyChangeNotifier, never()).signalPropertyValueChanged(anyString(), anyString(), anyString(), anyBoolean());
    }

    /** The reset of a deployment-owned property is refused the same way, row or no row. */
    @Test
    public void resetPropertyValue_refusesADeploymentOwnedPropertyBeforeTouchingTheRow() {
        doThrow(new HarmonyPropertyLockedException(DOMIBUS_CACHE_LOCATION, null, null, Reason.DEPLOYMENT_ONLY, "DEPLOYMENT_ONLY"))
                .when(harmonyConfigurationLockResolver).refuseWhenLocked(domain, DOMIBUS_CACHE_LOCATION);

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.resetPropertyValue(domain, DOMIBUS_CACHE_LOCATION, true));

        verify(harmonyConfigurationLockResolver).refuseWhenLocked(domain, DOMIBUS_CACHE_LOCATION);
        verify(harmonyPropertyStore, never()).deleteRow(any(), anyString());
    }

    @Test
    public void setPropertyValue_MultiTenancy_Domain_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        String propKey = domain.getCode() + "." + propertyName;

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getPropertyKeyForDomain(domain, propertyName)).thenReturn(propKey);

        doReturn(new StoredChange(false, null, propertyValue)).when(propertyChangeManager).saveInFileOrExternalRepository(eq(domain), eq(propertyName), eq(propertyValue));

        propertyChangeManager.doSetPropertyValue(domain, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).saveInFileOrExternalRepository(domain, propertyName, propertyValue);
    }

    @Test
    void setPropertyValue_MultiTenancy_Domain_GlobalProp_delegatesTheRowToTheStore() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL, false);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        propertyChangeManager.doSetPropertyValue(domain, prop, propertyName, propertyValue);

        // the durable store keys a global property under the default-domain sentinel,
        // including a write requested while a domain is selected
        verify(harmonyPropertyStore, times(1)).saveRow(domain, propertyName, propertyValue);
    }

    @Test
    public void setPropertyValue_MultiTenancy_NoDomain_SuperProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN_AND_SUPER, true);
        String propKey = "super." + propertyName;

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getPropertyKeyForSuper(propertyName)).thenReturn(propKey);

        doReturn(new StoredChange(false, null, propertyValue)).when(propertyChangeManager).saveInFileOrExternalRepository(eq(null), eq(propertyName), eq(propertyValue));

        propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).saveInFileOrExternalRepository(null, propertyName, propertyValue);
    }

    @Test
    public void setPropertyValue_MultiTenancy_NoDomain_GlobalProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.GLOBAL_AND_DOMAIN, true);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        doReturn(new StoredChange(false, null, propertyValue)).when(propertyChangeManager).saveInFileOrExternalRepository(eq(null), eq(propertyName), eq(propertyValue));

        propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).saveInFileOrExternalRepository(null, propertyName, propertyValue);
    }

    @Test
    void setPropertyValue_MultiTenancy_NoDomain_DomainProp() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);

        Assertions.assertThrows(DomibusPropertyException.class,
                () -> propertyChangeManager.doSetPropertyValue(null, prop, propertyName, propertyValue));

        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    public void setPropertyValue_SingleTenancy() {
        when(propertyProviderHelper.isMultiTenantAware()).thenReturn(false);

        doReturn(new StoredChange(false, null, propertyValue)).when(propertyChangeManager).saveInFileOrExternalRepository(eq(domain), eq(propertyName), eq(propertyValue));

        propertyChangeManager.doSetPropertyValue(domain, null, propertyName, propertyValue);

        verify(propertyChangeManager, times(1)).saveInFileOrExternalRepository(domain, propertyName, propertyValue);
    }

    /**
     * A rejected change is compensated at the store, by the change the write handed back, never by
     * re-persisting the old effective value: the three outcomes reach the caller on the rejection
     * and as the frozen suffixes, and this node republishes the durable state whatever the outcome.
     * A rejection without a cause of its own becomes the cause, and is not attached a second time.
     */
    @Test
    public void listenerRejection_restoresThePredecessorAndReportsIt() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "oldStored", propertyValue);
        DomibusPropertyException listenerRejection = new DomibusPropertyException("rejected");

        doThrow(listenerRejection).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
        when(harmonyPropertyStore.restoreIfUnchanged(domain, propertyName, change)).thenReturn(HarmonyPropertyStore.Restoration.RESTORED);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                propertyChangeManager.signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, change));

        assertEquals("rejected (previous value restored)", reported.getMessage());
        assertEquals(Outcome.RESTORED, reported.getOutcome());
        assertEquals(propertyName, reported.getPropertyName());
        assertEquals(domainCode, reported.getDomainCode());
        Assertions.assertSame(listenerRejection, reported.getCause());
        assertEquals(0, reported.getSuppressed().length);
        verify(harmonyPropertyStore, times(1)).restoreIfUnchanged(domain, propertyName, change);
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        verify(harmonyPropertyStore, never()).deleteRow(any(), anyString());
        // the republication takes the write's order: the snapshot first, the cached entry after
        InOrder republication = inOrder(harmonyPropertyStore, domibusLocalCacheService);
        republication.verify(harmonyPropertyStore).refreshSnapshot();
        republication.verify(domibusLocalCacheService).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
    }

    /**
     * The immediate cause is the listener's, not the deepest one, while the message states the
     * deepest reason. The rejection that carried the cause is replaced and stays suppressed.
     */
    @Test
    public void listenerRejection_reportsALaterChangeLeftAlone() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(false, null, propertyValue);
        IllegalStateException listenerFailure = new IllegalStateException("listener failed", new IllegalArgumentException("deepest reason"));
        DomibusPropertyException listenerRejection = new DomibusPropertyException("Exception executing listener", listenerFailure);

        doThrow(listenerRejection).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
        when(harmonyPropertyStore.restoreIfUnchanged(domain, propertyName, change)).thenReturn(HarmonyPropertyStore.Restoration.SKIPPED);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                propertyChangeManager.signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, change));

        assertEquals("deepest reason (a later change was found, nothing restored)", reported.getMessage());
        assertEquals(Outcome.SKIPPED, reported.getOutcome());
        Assertions.assertSame(listenerFailure, reported.getCause());
        Assertions.assertArrayEquals(new Throwable[]{listenerRejection}, reported.getSuppressed());
    }

    @Test
    public void listenerRejection_reportsAFailedRestorationAsUnconfirmedAndStillRepublishes() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "oldStored", propertyValue);
        IllegalStateException restorationFailure = new IllegalStateException("lock wait exceeded");

        doThrow(new DomibusPropertyException("rejected")).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
        when(harmonyPropertyStore.restoreIfUnchanged(domain, propertyName, change)).thenThrow(restorationFailure);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                propertyChangeManager.signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, change));

        assertEquals("rejected (restoration failed or unconfirmed, inspect the stored value)", reported.getMessage());
        assertEquals(Outcome.UNCONFIRMED, reported.getOutcome());
        Assertions.assertArrayEquals(new Throwable[]{restorationFailure}, reported.getSuppressed());
        verify(harmonyPropertyStore, times(1)).refreshSnapshot();
    }

    /** A secret the Vault took has no store row to put back: the outcome is reported as unconfirmed. */
    @Test
    public void listenerRejection_ofAVaultStoredSecretIsUnconfirmed() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);

        doThrow(new DomibusPropertyException("rejected")).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                propertyChangeManager.signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, null));

        assertEquals("rejected (restoration failed or unconfirmed, inspect the stored value)", reported.getMessage());
        assertEquals(Outcome.UNCONFIRMED, reported.getOutcome());
        verify(harmonyPropertyStore, never()).restoreIfUnchanged(any(), anyString(), any());
    }

    /**
     * What fails while this node republishes after a confirmed restoration is attached to the
     * rejection: neither the rejection nor its outcome is replaced, and a failed store re-read does
     * not skip the eviction.
     */
    @Test
    public void listenerRejection_keepsAConfirmedRestorationWhenTheRepublicationFails() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "oldStored", propertyValue);
        IllegalStateException evictionFailure = new IllegalStateException("cache unavailable");
        IllegalStateException refreshFailure = new IllegalStateException("store unavailable");

        doThrow(new DomibusPropertyException("rejected")).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
        when(harmonyPropertyStore.restoreIfUnchanged(domain, propertyName, change)).thenReturn(HarmonyPropertyStore.Restoration.RESTORED);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");
        doThrow(evictionFailure).when(domibusLocalCacheService).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
        doThrow(refreshFailure).when(harmonyPropertyStore).refreshSnapshot();

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                propertyChangeManager.signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, change));

        assertEquals("rejected (previous value restored)", reported.getMessage());
        assertEquals(Outcome.RESTORED, reported.getOutcome());
        Assertions.assertArrayEquals(new Throwable[]{refreshFailure, evictionFailure}, reported.getSuppressed());
        verify(harmonyPropertyStore, times(1)).refreshSnapshot();
    }

    /**
     * The rejection a plugin raises reaches the caller as it does without the compensation: a
     * caller reading the immediate cause finds the plugin's own failure. The wrapper the notifier
     * builds around it is the one replaced, and it stays attached as built.
     */
    @Test
    public void aPluginListenerRejection_keepsThePluginFailureAsTheImmediateCause() {
        String fsPluginEnabled = "fsplugin.domain.enabled";
        Domain defaultDomain = new Domain("default", "default");
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(fsPluginEnabled, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "true", "false");
        ConfigurationException pluginFailure = new ConfigurationException(
                "Cannot disable the plugin [backendFSPlugin] on domain [default] because there won't remain any enabled plugins.");
        PluginPropertyChangeListener pluginListener = mock(PluginPropertyChangeListener.class);
        SignalService signalService = mock(SignalService.class);

        when(pluginListener.handlesProperty(fsPluginEnabled)).thenReturn(true);
        doThrow(pluginFailure).when(pluginListener).propertyValueChanged("default", fsPluginEnabled, "false");
        when(harmonyPropertyStore.restoreIfUnchanged(defaultDomain, fsPluginEnabled, change)).thenReturn(HarmonyPropertyStore.Restoration.RESTORED);
        when(propertyProviderHelper.getCacheKeyValue(defaultDomain, prop)).thenReturn("cacheKey");
        PropertyChangeManager manager = managerNotifying(new PropertyChangeNotifierImpl(List.of(), List.of(pluginListener), signalService));

        HarmonyPropertyChangeException reported = Assertions.assertThrows(HarmonyPropertyChangeException.class, () ->
                manager.signalPropertyValueChanged(defaultDomain, fsPluginEnabled, "false", true, prop, change));

        Assertions.assertSame(pluginFailure, reported.getCause());
        assertEquals(pluginFailure.getMessage() + " (previous value restored)", reported.getMessage());
        assertEquals(fsPluginEnabled, reported.getPropertyName());
        assertEquals("default", reported.getDomainCode());
        assertEquals(Outcome.RESTORED, reported.getOutcome());
        assertEquals(1, reported.getSuppressed().length);
        Throwable replaced = reported.getSuppressed()[0];
        assertEquals("Exception executing listener eu.domibus.core.property.PluginPropertyChangeListenerAdapter"
                + " for property fsplugin.domain.enabled", replaced.getMessage());
        Assertions.assertSame(pluginFailure, replaced.getCause());
        Assertions.assertTrue(Arrays.stream(replaced.getStackTrace()).anyMatch(frame -> frame.getMethodName().equals("notifyListener")));
        // a rejected change is never announced to the other nodes
        verifyNoInteractions(signalService);
    }

    /**
     * Once the listeners applied the change, a notice the other nodes never receive is no
     * rejection: nothing is compensated and the caller sees the change succeed.
     */
    @Test
    public void aFailedNoticeAfterTheLocalApplicationIsNotARejection() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "oldStored", propertyValue);
        DomibusPropertyChangeListener listener = mock(DomibusPropertyChangeListener.class);
        SignalService signalService = mock(SignalService.class);

        when(listener.handlesProperty(propertyName)).thenReturn(true);
        doThrow(new IllegalStateException("broker unreachable")).when(signalService)
                .signalDomibusPropertyChange(domainCode, propertyName, StringUtils.EMPTY);

        managerNotifying(new PropertyChangeNotifierImpl(List.of(listener), List.of(), signalService))
                .signalPropertyValueChanged(domain, propertyName, propertyValue, true, prop, change);

        verify(listener, times(1)).propertyValueChanged(domainCode, propertyName, propertyValue);
        verify(signalService, times(1)).signalDomibusPropertyChange(domainCode, propertyName, StringUtils.EMPTY);
        verifyNoMoreInteractions(signalService);
        verify(harmonyPropertyStore, never()).restoreIfUnchanged(any(), anyString(), any());
    }

    @Test
    public void aChangeNotBroadcastIsAppliedLocallyAndNeverSignalled() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        StoredChange change = new StoredChange(true, "oldStored", propertyValue);
        DomibusPropertyChangeListener listener = mock(DomibusPropertyChangeListener.class);
        SignalService signalService = mock(SignalService.class);

        when(listener.handlesProperty(propertyName)).thenReturn(true);

        managerNotifying(new PropertyChangeNotifierImpl(List.of(listener), List.of(), signalService))
                .signalPropertyValueChanged(domain, propertyName, propertyValue, false, prop, change);

        verify(listener, times(1)).propertyValueChanged(domainCode, propertyName, propertyValue);
        verifyNoInteractions(signalService);
    }

    private PropertyChangeManager managerNotifying(PropertyChangeNotifierImpl propertyChangeNotifier) {
        return new PropertyChangeManager(globalPropertyMetadataManager, propertyRetrieveManager, propertyProviderHelper,
                propertyChangeNotifier, domibusLocalCacheService, null, null, harmonyPropertyStore,
                harmonyConfigurationLockResolver, harmonyTlsResourceAuthority);
    }

    /**
     * The resource authority judges a store association before the row moves: a set on the
     * submitted value, a reset on the value the ladder serves with this scope's row masked.
     */
    @Test
    public void setPropertyValue_refusesAnAssociationTheResourceAuthorityRejectsBeforeTheRowMoves() {
        String location = DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
        when(globalPropertyMetadataManager.getPropertyMetadata(location))
                .thenReturn(new DomibusPropertyMetadata(location, DomibusPropertyMetadata.Usage.DOMAIN, true));
        doThrow(new HarmonyPropertyLockedException(Reason.PLATFORM_RESOURCE, location, "PLATFORM",
                "HARMONY_TLS_TRUSTSTORE_PATH", "refused"))
                .when(harmonyTlsResourceAuthority).requireCoherentAssociation(domain, location, "/security/tls-truststore.p12");

        HarmonyPropertyLockedException refusal = Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.setPropertyValue(domain, location, "/security/tls-truststore.p12", true));

        assertEquals(Reason.PLATFORM_RESOURCE, refusal.getReason());
        assertEquals("HARMONY_TLS_TRUSTSTORE_PATH", refusal.getLockedByVariable());
        verify(propertyChangeManager, never()).doSetPropertyValue(any(), any(), anyString(), anyString());
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    public void setPropertyValue_judgesAnAdmittedAssociationOnTheSubmittedValue() {
        String location = DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
        DomibusPropertyMetadata propMeta = new DomibusPropertyMetadata(location, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(location)).thenReturn(propMeta);
        doReturn(new StoredChange(false, null, "/data/own.p12"))
                .when(propertyChangeManager).saveInFileOrExternalRepository(domain, location, "/data/own.p12");

        propertyChangeManager.setPropertyValue(domain, location, "/data/own.p12", false);

        verify(harmonyTlsResourceAuthority).requireCoherentAssociation(domain, location, "/data/own.p12");
        verify(propertyChangeManager).saveInFileOrExternalRepository(domain, location, "/data/own.p12");
    }

    @Test
    public void resetPropertyValue_judgesTheValueTheLadderServesWithoutTheRowBeforeDeletingIt() {
        String location = DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION;
        when(globalPropertyMetadataManager.getPropertyMetadata(location))
                .thenReturn(new DomibusPropertyMetadata(location, DomibusPropertyMetadata.Usage.DOMAIN, true));
        when(harmonyPropertyStore.<String>withRowMasked(eq(domain), eq(location), any()))
                .thenAnswer(read -> read.<Supplier<String>>getArgument(2).get());
        when(propertyRetrieveManager.getInternalProperty(domain, location)).thenReturn("/security/tls-truststore.p12");
        doThrow(new HarmonyPropertyLockedException(Reason.PLATFORM_RESOURCE, location, "PLATFORM",
                "HARMONY_TLS_TRUSTSTORE_PATH", "refused"))
                .when(harmonyTlsResourceAuthority).requireCoherentAssociation(domain, location, "/security/tls-truststore.p12");

        Assertions.assertThrows(HarmonyPropertyLockedException.class,
                () -> propertyChangeManager.resetPropertyValue(domain, location, true));

        verify(harmonyPropertyStore, never()).deleteRow(any(), anyString());
    }

    @Test
    public void applyClusterPropertyChange_dropsStaleOverlayAndReResolvesWithoutPersisting() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");
        // the resolution now returns the peer's value (from the refreshed store in production)
        when(propertyRetrieveManager.getInternalProperty(domain, propertyName)).thenReturn("newValue");

        propertyChangeManager.applyClusterPropertyChange(domain, propertyName);

        // the signal is value-agnostic: the store snapshot reloads and the value is re-resolved
        // rather than pinned from a payload
        verify(harmonyPropertyStore, times(1)).refreshSnapshot();
        verify(domibusLocalCacheService, times(1)).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
        verify(propertyChangeNotifier, times(1)).signalPropertyValueChanged(domain.getCode(), propertyName, "newValue", false);
        // a peer never re-persists the shared store
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    public void applyClusterPropertyChange_reset_reResolvesToTheNextSource() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");
        // a peer reset deleted the store row, so the value re-resolves to the catalog/factory default
        when(propertyRetrieveManager.getInternalProperty(domain, propertyName)).thenReturn("defaultValue");

        propertyChangeManager.applyClusterPropertyChange(domain, propertyName);

        // same single path as a set: reload, re-resolve (here to the next source), never persist
        verify(propertyChangeNotifier, times(1)).signalPropertyValueChanged(domain.getCode(), propertyName, "defaultValue", false);
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    @Test
    public void applyClusterPropertyChange_whenAListenerRejectsTheChange_keepsTheStoreUnchangedAndDoesNotRePersist() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");
        when(propertyRetrieveManager.getInternalProperty(domain, propertyName)).thenReturn("reResolvedValue");

        // a change listener on this peer rejects the propagated change
        doThrow(new DomibusPropertyException("rejected")).when(propertyChangeNotifier)
                .signalPropertyValueChanged(domain.getCode(), propertyName, "reResolvedValue", false);

        // the rejection is swallowed, not propagated. Reads on the peer already resolve the store value.
        propertyChangeManager.applyClusterPropertyChange(domain, propertyName);

        // the editing node already committed the store row, so a rejected propagated change never re-persists
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
        // the cache is evicted once before the listener and again in the rejection handler
        verify(domibusLocalCacheService, times(2)).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
    }

    @Test
    public void resetPropertyValue_deletesTheRow_andSignalsTheResolvedValue() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        StoredChange change = new StoredChange(true, "editedValue", null);
        when(harmonyPropertyStore.deleteRow(domain, propertyName)).thenReturn(change);
        // the re-resolved next-source value once the row is deleted (the same read answers the Vault switch, as inactive)
        when(propertyRetrieveManager.getInternalProperty(eq(domain), anyString())).thenReturn("defaultValue");

        propertyChangeManager.resetPropertyValue(domain, propertyName, true);

        verify(harmonyPropertyStore, times(1)).deleteRow(domain, propertyName);
        verify(harmonyPropertyStore, times(1)).refreshSnapshot();
        // the listeners and peers receive the re-resolved (next-source) value, not the deleted one
        verify(propertyChangeManager).signalPropertyValueChanged(domain, propertyName, "defaultValue", true, prop, change);
        verify(harmonyPropertyStore, never()).saveRow(any(), anyString(), anyString());
    }

    /**
     * A write publishes the snapshot, then drops the cached entry of the key, then notifies the
     * listeners. The wrong implementations this refutes: a publication that leaves in the cache
     * the entry the write's own lock read put there, so the next read serves the previous value,
     * and one that drops it only after the listeners ran, so a listener re-reading the property
     * is served the previous value.
     */
    @Test
    public void setPropertyValue_publishesTheSnapshotThenDropsTheCachedEntryBeforeTheListenersRun() {
        String propertyName = DOMIBUS_SEND_MESSAGE_MESSAGE_ID_PATTERN;
        DomibusPropertyMetadata propMeta = props.get(propertyName);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(propMeta);
        when(propertyProviderHelper.getCacheKeyValue(domain, propMeta)).thenReturn("cacheKey");
        doReturn(new StoredChange(true, "old", propertyValue)).when(propertyChangeManager).saveInFileOrExternalRepository(domain, propertyName, propertyValue);

        propertyChangeManager.setPropertyValue(domain, propertyName, propertyValue, false);

        InOrder publication = inOrder(harmonyPropertyStore, domibusLocalCacheService, propertyChangeNotifier);
        publication.verify(harmonyPropertyStore).refreshSnapshot();
        publication.verify(domibusLocalCacheService).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
        publication.verify(propertyChangeNotifier).signalPropertyValueChanged(domainCode, propertyName, propertyValue, false);
    }

    /**
     * A reset publishes the same way: the snapshot without the row, then the dropped entry, then
     * the listeners. The wrong implementations this refutes: a publication that leaves in the cache
     * the entry the delete's own lock read put there, so the next read still serves the deleted
     * value, and one that drops it only after the listeners ran.
     */
    @Test
    public void resetPropertyValue_publishesTheSnapshotThenDropsTheCachedEntryBeforeTheListenersRun() {
        DomibusPropertyMetadata prop = new DomibusPropertyMetadata(propertyName, DomibusPropertyMetadata.Usage.DOMAIN, true);
        when(globalPropertyMetadataManager.getPropertyMetadata(propertyName)).thenReturn(prop);
        when(propertyProviderHelper.getCacheKeyValue(domain, prop)).thenReturn("cacheKey");
        when(harmonyPropertyStore.deleteRow(domain, propertyName)).thenReturn(new StoredChange(true, "editedValue", null));
        when(propertyRetrieveManager.getInternalProperty(eq(domain), anyString())).thenReturn("defaultValue");

        propertyChangeManager.resetPropertyValue(domain, propertyName, false);

        InOrder publication = inOrder(harmonyPropertyStore, domibusLocalCacheService, propertyChangeNotifier);
        publication.verify(harmonyPropertyStore).deleteRow(domain, propertyName);
        publication.verify(harmonyPropertyStore).refreshSnapshot();
        publication.verify(domibusLocalCacheService).evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, "cacheKey");
        publication.verify(propertyChangeNotifier).signalPropertyValueChanged(domainCode, propertyName, "defaultValue", false);
    }
}
