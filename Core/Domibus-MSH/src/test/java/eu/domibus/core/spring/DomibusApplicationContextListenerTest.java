package eu.domibus.core.spring;

import eu.domibus.api.cluster.ClusterNodeIdentifierService;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.encryption.EncryptionService;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.multitenancy.ExecutorExceptionHandler;
import eu.domibus.api.multitenancy.ExecutorWaitPolicy;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.api.pmode.PModeInitializer;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.core.jms.MessageListenerContainerInitializer;
import eu.domibus.core.message.dictionary.StaticDictionaryService;
import eu.domibus.core.metrics.JmsQueueCountSetScheduler;
import eu.domibus.core.payload.persistence.DomibusPayloadManagerSpiProviderImpl;
import eu.domibus.core.payload.persistence.PayloadPersistence;
import eu.domibus.core.pmode.HarmonyPModeRecoveryException;
import eu.domibus.core.plugin.initializer.PluginInitializerProvider;
import eu.domibus.core.plugin.routing.BackendFilterInitializerService;
import eu.domibus.core.plugin.routing.RoutingService;
import eu.domibus.core.property.DomibusPropertyValidatorService;
import eu.domibus.core.property.GatewayConfigurationValidator;
import eu.domibus.core.property.HarmonyConfigBootReport;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyException;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import eu.domibus.core.user.ui.HarmonyInitialAdminAccount;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;

import jakarta.xml.ws.Endpoint;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
@ExtendWith(JMockitExtension.class)
public class DomibusApplicationContextListenerTest {

    @Tested
    DomibusApplicationContextListener domibusApplicationContextListener;

    @Injectable
    protected BackendFilterInitializerService backendFilterInitializerService;

    @Injectable
    protected EncryptionService encryptionService;

    @Injectable
    PModeInitializer pModeInitializer;

    @Injectable
    DomibusPayloadManagerSpiProviderImpl domibusPayloadManagerSpiProvider;

    @Injectable
    protected MessageListenerContainerInitializer messageListenerContainerInitializer;

    @Injectable
    protected JmsQueueCountSetScheduler jmsQueueCountSetScheduler;

    @Injectable
    PayloadPersistence payloadPersistence;

    @Injectable
    protected RoutingService routingService;

    @Injectable
    protected DomibusQuartzStarter domibusQuartzStarter;

    @Injectable
    protected EArchiveFileStorageProvider eArchiveFileStorageProvider;

    @Injectable
    protected PluginInitializerProvider pluginInitializerProvider;

    @Injectable
    protected StaticDictionaryService staticDictionaryService;

    @Injectable
    protected DomibusTaskExecutor domainTaskExecutor;

    @Injectable
    protected DomibusConfigurationService domibusConfigurationService;

    @Injectable
    GatewayConfigurationValidator gatewayConfigurationValidator;

    @Injectable
    MultiDomainCryptoService multiDomainCryptoService;

    @Injectable
    TLSMshCertificateManager tlsMshCertificateManager;

    @Injectable
    DomibusPropertyValidatorService domibusPropertyValidatorService;

    @Injectable
    BackendConnectorService backendConnectorService;

    @Injectable
    Endpoint mshEndpoint;

    @Injectable
    ClusterNodeIdentifierService clusterNodeIdentifierService;

    @Injectable
    HarmonyConfigBootReport harmonyConfigBootReport;

    @Injectable
    HarmonyInitialAdminAccount harmonyInitialAdminAccount;

    @Injectable
    HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

    @Test
    public void onApplicationEventThatShouldBeDiscarded(@Injectable ContextRefreshedEvent event,
                                                        @Injectable ApplicationContext applicationContext) {
        new Expectations() {{
            event.getApplicationContext();
            result = applicationContext;

            applicationContext.getParent();
            result = null;
        }};

        domibusApplicationContextListener.onApplicationEvent(event);

        new FullVerifications() {{
            encryptionService.initEncryption();
            times = 0;

            backendFilterInitializerService.updateMessageFilters();
            times = 0;
        }};
    }

    @Test
    public void onApplicationEvent(@Injectable ContextRefreshedEvent event,
                                   @Injectable ApplicationContext applicationContext,
                                   @Injectable ApplicationContext parent) {

        domibusApplicationContextListener.executeSynchronized(true);

        new Verifications() {{
            harmonyInitialAdminAccount.provision();
            times = 1;

            staticDictionaryService.createStaticDictionaryEntries();
            times = 1;

            encryptionService.initEncryption();
            times = 1;

            backendFilterInitializerService.updateMessageFilters();
            times = 1;
        }};
    }

    @Test
    public void initializeRunsTheConfigInitializerBetweenTheSynchronizedAndNonSynchronizedPhases() {
        domibusApplicationContextListener.initialize();

        // the store fill must precede the non-synchronized phase, whose first consumer is the
        // property validator: it reads store-backed values the initializer just loaded
        new VerificationsInOrder() {{
            domainTaskExecutor.executeWithLock((Callable<Boolean>) any, anyString, anyString,
                    null, null, (ExecutorWaitPolicy) any, anyLong, (TimeUnit) any,
                    (ExecutorExceptionHandler) any);
            harmonyConfigBootReport.report();
            domibusPropertyValidatorService.enforceValidation();
        }};
    }

    /**
     * The handler this listener hands the executor exists to warn away the initialization errors a
     * node may carry on from. A custody failure of the property-encryption key is not one of them:
     * a node that goes on serving answers with values it cannot decrypt, or has written a fresh key
     * over the one those values were encrypted under. It travels out of the handler, past the catch
     * that logs an initialization error, and reaches the context boundary that stops the node.
     */
    @Test
    public void aKeyCustodyFailureIsNotWarnedAwayByTheInitializationHandlers() {
        theExecutorHandsItsHandler(new DomibusSynchronizationException(
                new HarmonyEncryptionKeyException("the key could not be settled")));

        // that it escapes is the assertion: the configuration initializer and the whole
        // non-synchronized phase are invoked after this catch, so they cannot have run
        HarmonyEncryptionKeyException custodyFailure = Assertions.assertThrows(
                HarmonyEncryptionKeyException.class, () -> domibusApplicationContextListener.initialize());

        Assertions.assertTrue(HarmonyEncryptionKeyException.isPresentIn(custodyFailure.getCause()));
    }

    /**
     * The same holds for a PMode configuration the start could not re-establish after a failed
     * upload: a node that went on serving would run a configuration nobody can account for, so the
     * refusal travels out of the handler, past the catch, to the context boundary that stops the node.
     */
    @Test
    public void aPModeRecoveryFailureIsNotWarnedAwayByTheInitializationHandlers() {
        theExecutorHandsItsHandler(new DomibusSynchronizationException(
                new HarmonyPModeRecoveryException("the committed configuration could not be reloaded",
                        new IllegalStateException("the reload failed"))));

        HarmonyPModeRecoveryException refusal = Assertions.assertThrows(
                HarmonyPModeRecoveryException.class, () -> domibusApplicationContextListener.initialize());

        Assertions.assertTrue(HarmonyPModeRecoveryException.isPresentIn(refusal.getCause()));
    }

    /**
     * When the executor throws the task's failure instead of handing it to the handler, the
     * listener's own catch recognises the refusal and rethrows it, so it reaches the context
     * boundary on that path too.
     */
    @Test
    public void aPModeRecoveryFailureThrownByTheExecutorIsRethrownByTheCatch() {
        new Expectations() {{
            domainTaskExecutor.executeWithLock((Callable<Boolean>) any, anyString, anyString,
                    null, null, (ExecutorWaitPolicy) any, anyLong, (TimeUnit) any,
                    (ExecutorExceptionHandler) any);
            result = new DomibusSynchronizationException(
                    new HarmonyPModeRecoveryException("the committed configuration could not be reloaded",
                            new IllegalStateException("the reload failed")));
        }};

        HarmonyPModeRecoveryException refusal = Assertions.assertThrows(
                HarmonyPModeRecoveryException.class, () -> domibusApplicationContextListener.initialize());

        Assertions.assertTrue(refusal.getMessage().contains(
                "The PMode configuration could not be re-established during initialization"), refusal.getMessage());
        Assertions.assertTrue(HarmonyPModeRecoveryException.isPresentIn(refusal.getCause()));
    }

    /**
     * A wait that expired says nothing about the work it was waiting for, whose worker may still be
     * running. Reporting that as an initialization that merely logged a warning would let the node
     * advance to serving on an outcome nobody observed.
     */
    @Test
    public void aBootstrapWaitThatExpiresStopsTheNodeInsteadOfAdvancing() {
        theExecutorHandsItsHandler(new TimeoutException("the initialization did not answer in time"));

        Assertions.assertThrows(DomibusCoreException.class,
                () -> domibusApplicationContextListener.initialize());
    }

    /** An interrupted wait leaves the same unknown outcome, and the executor already restored the flag. */
    @Test
    public void aBootstrapWaitThatIsInterruptedStopsTheNodeInsteadOfAdvancing() {
        theExecutorHandsItsHandler(new InterruptedException("the initialization wait was interrupted"));

        Assertions.assertThrows(DomibusCoreException.class,
                () -> domibusApplicationContextListener.initialize());
    }

    /** The executor as it behaves when the work it was given did not report success. */
    private void theExecutorHandsItsHandler(Throwable outcome) {
        new Expectations() {{
            domainTaskExecutor.executeWithLock((Callable<Boolean>) any, anyString, anyString,
                    null, null, (ExecutorWaitPolicy) any, anyLong, (TimeUnit) any,
                    (ExecutorExceptionHandler) any);
            result = new Delegate<Object>() {
                Object executeWithLock(Callable<Boolean> task, String dbLockKey, String javaLockKey,
                                       Object domain, Object authentication, ExecutorWaitPolicy waitPolicy,
                                       Long timeout, TimeUnit timeUnit, ExecutorExceptionHandler errorHandler) {
                    errorHandler.handleException(outcome);
                    return null;
                }
            };
        }};
    }

    /**
     * A test context never refreshes through the root hook that settles the property-encryption
     * key, so the test entry settles it first, before the synchronized phase whose encryption
     * bootstrap and store writes need it, and runs the config initializer between the phases.
     */
    @Test
    public void initializeForTestsSettlesTheKeyFirstAndRunsTheConfigInitializerBetweenThePhases() {
        domibusApplicationContextListener.initializeForTests();

        new VerificationsInOrder() {{
            harmonyEncryptionKeyFile.provisionAtConfiguredLocation();
            encryptionService.initEncryption();
            harmonyConfigBootReport.report();
            domibusPropertyValidatorService.enforceValidation();
        }};
    }

}
