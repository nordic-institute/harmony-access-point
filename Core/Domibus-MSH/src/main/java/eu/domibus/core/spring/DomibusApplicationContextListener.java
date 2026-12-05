package eu.domibus.core.spring;

import eu.domibus.api.cluster.ClusterNodeIdentifierService;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.encryption.EncryptionService;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.multitenancy.ExecutorExceptionHandler;
import eu.domibus.api.multitenancy.ExecutorWaitPolicy;
import eu.domibus.api.multitenancy.lock.DomibusSynchronizationException;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.plugin.BackendConnectorService;
import eu.domibus.api.pmode.PModeInitializer;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.core.earchive.storage.EArchiveFileStorageProvider;
import eu.domibus.core.ebms3.receiver.MSHWebserviceConfiguration;
import eu.domibus.core.jms.MessageListenerContainerInitializer;
import eu.domibus.core.message.dictionary.StaticDictionaryService;
import eu.domibus.core.metrics.JmsQueueCountSetScheduler;
import eu.domibus.core.payload.persistence.PayloadPersistence;
import eu.domibus.core.plugin.initializer.PluginInitializerProvider;
import eu.domibus.core.plugin.routing.BackendFilterInitializerService;
import eu.domibus.core.plugin.routing.RoutingService;
import eu.domibus.core.property.DomibusPropertyValidatorService;
import eu.domibus.core.property.GatewayConfigurationValidator;
import eu.domibus.core.property.HarmonyConfigBootReport;
import eu.domibus.core.pmode.HarmonyPModeRecoveryException;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyException;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import eu.domibus.core.user.ui.HarmonyInitialAdminAccount;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.initialize.PluginInitializer;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import jakarta.xml.ws.Endpoint;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * @author Cosmin Baciu
 * @author Ion Perpegel
 * @since 4.1
 */
@Component
public class DomibusApplicationContextListener {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusApplicationContextListener.class);

    private static final String INIT_LOCK = "initLock";

    public static final String SYNC_LOCK_KEY = "bootstrap-synchronization.lock";

    protected final EncryptionService encryptionService;

    protected final BackendFilterInitializerService backendFilterInitializerService;

    protected final StaticDictionaryService messageDictionaryService;

    protected final DomibusConfigurationService domibusConfigurationService;

    protected final DomibusTaskExecutor domainTaskExecutor;

    protected final GatewayConfigurationValidator gatewayConfigurationValidator;

    protected final MultiDomainCryptoService multiDomainCryptoService;

    protected final TLSMshCertificateManager tlsMshCertificateManager;

    protected final DomibusPropertyValidatorService domibusPropertyValidatorService;

    protected final BackendConnectorService backendConnectorService;

    protected final MessageListenerContainerInitializer messageListenerContainerInitializer;

    protected JmsQueueCountSetScheduler jmsQueueCountSetScheduler;

    protected PayloadPersistence payloadPersistence;

    protected RoutingService routingService;

    protected DomibusQuartzStarter domibusQuartzStarter;

    protected EArchiveFileStorageProvider eArchiveFileStorageProvider;

    protected PluginInitializerProvider pluginInitializerProvider;

    private final ClusterNodeIdentifierService clusterNodeIdentifierService;

    protected Endpoint mshEndpoint;

    protected PModeInitializer pModeInitializer;

    private final HarmonyConfigBootReport harmonyConfigBootReport;

    private final HarmonyInitialAdminAccount harmonyInitialAdminAccount;

    private final HarmonyEncryptionKeyFile harmonyEncryptionKeyFile;

    public DomibusApplicationContextListener(EncryptionService encryptionService,
                                             BackendFilterInitializerService backendFilterInitializerService,
                                             StaticDictionaryService messageDictionaryService,
                                             DomibusConfigurationService domibusConfigurationService,
                                             DomibusTaskExecutor domainTaskExecutor,
                                             GatewayConfigurationValidator gatewayConfigurationValidator,
                                             MultiDomainCryptoService multiDomainCryptoService,
                                             TLSMshCertificateManager tlsMshCertificateManager,
                                             DomibusPropertyValidatorService domibusPropertyValidatorService,
                                             BackendConnectorService backendConnectorService,
                                             MessageListenerContainerInitializer messageListenerContainerInitializer,
                                             JmsQueueCountSetScheduler jmsQueueCountSetScheduler,
                                             PayloadPersistence payloadPersistence,
                                             RoutingService routingService,
                                             DomibusQuartzStarter domibusQuartzStarter,
                                             EArchiveFileStorageProvider eArchiveFileStorageProvider,
                                             PluginInitializerProvider pluginInitializerProvider,
                                             @Qualifier(MSHWebserviceConfiguration.MSH_BEAN_NAME) Endpoint mshEndpoint,
                                             ClusterNodeIdentifierService clusterNodeIdentifierService,
                                             PModeInitializer pModeInitializer,
                                             HarmonyConfigBootReport harmonyConfigBootReport,
                                             HarmonyInitialAdminAccount harmonyInitialAdminAccount,
                                             HarmonyEncryptionKeyFile harmonyEncryptionKeyFile) {
        this.encryptionService = encryptionService;
        this.backendFilterInitializerService = backendFilterInitializerService;
        this.messageDictionaryService = messageDictionaryService;
        this.domibusConfigurationService = domibusConfigurationService;
        this.domainTaskExecutor = domainTaskExecutor;
        this.gatewayConfigurationValidator = gatewayConfigurationValidator;
        this.multiDomainCryptoService = multiDomainCryptoService;
        this.tlsMshCertificateManager = tlsMshCertificateManager;
        this.domibusPropertyValidatorService = domibusPropertyValidatorService;
        this.backendConnectorService = backendConnectorService;
        this.messageListenerContainerInitializer = messageListenerContainerInitializer;
        this.jmsQueueCountSetScheduler = jmsQueueCountSetScheduler;
        this.payloadPersistence = payloadPersistence;
        this.routingService = routingService;
        this.domibusQuartzStarter = domibusQuartzStarter;
        this.eArchiveFileStorageProvider = eArchiveFileStorageProvider;
        this.pluginInitializerProvider = pluginInitializerProvider;
        this.clusterNodeIdentifierService = clusterNodeIdentifierService;
        this.mshEndpoint = mshEndpoint;
        this.pModeInitializer = pModeInitializer;
        this.harmonyConfigBootReport = harmonyConfigBootReport;
        this.harmonyInitialAdminAccount = harmonyInitialAdminAccount;
        this.harmonyEncryptionKeyFile = harmonyEncryptionKeyFile;
    }

    @EventListener
    public void onApplicationEvent(ContextRefreshedEvent event) {
        LOG.info("Start processing ContextRefreshedEvent");

        final ApplicationContext applicationContext = event.getApplicationContext();
        if (applicationContext.getParent() == null) {
            LOG.info("Skipping event: we are processing only the web application context event");
            return;
        }

        try {
            initialize();
        } catch (Exception ex) {
            LOG.error("Error during initialization. Shutting down.", ex);
            ShutdownUtils.shutdownDomibus(applicationContext);
        }
        LOG.info("Finished processing ContextRefreshedEvent");
    }

    public void initialize() {
        try {
            executeWithLock(() -> executeSynchronized(true));
        } catch (DomainTaskException | DomibusSynchronizationException ex) {
            // a custody failure of the property-encryption key, or a PMode configuration the start
            // could not re-establish, is not one of the initialization errors this node may carry
            // on from: each reaches the context boundary and stops it
            if (HarmonyEncryptionKeyException.isPresentIn(ex)) {
                throw new HarmonyEncryptionKeyException(
                        "The property-encryption key could not be settled during initialization", ex);
            }
            if (HarmonyPModeRecoveryException.isPresentIn(ex)) {
                throw new HarmonyPModeRecoveryException(
                        "The PMode configuration could not be re-established during initialization", ex);
            }
            Throwable cause = ExceptionUtils.getRootCause(ex);
            LOG.error("Error executing application initialization code:", cause);
        }
        // between the phases on purpose: it needs the synchronized initialization done (encryption
        // bootstrap) and reports the installed configuration before the non-synchronized phase. Its
        // failures propagate to the caller and shut the node down.
        harmonyConfigBootReport.report();
        executeNonSynchronized(true);
    }

    public void initializeForTests() {
        // the root context's refresh settles the property-encryption key before anything here
        // runs, and a test context never refreshes through it: the key is settled here instead,
        // in the general context the caller established, and a custody failure propagates
        harmonyEncryptionKeyFile.provisionAtConfiguredLocation();
        executeSynchronized(false);
        harmonyConfigBootReport.report();
        executeNonSynchronized(false);
    }

    /**
     * Method executed in a serial/sync mode (if in a cluster environment)
     * Add code that needs to be executed with regard to other nodes in the cluster
     */
    protected void executeSynchronized(boolean completeInitialization) {
        LOG.info("Executing in synchronized mode");

        if(domibusConfigurationService.isClusterDeployment()) {
            clusterNodeIdentifierService.fetchOrCreateNodeId();
        }

        messageDictionaryService.createStaticDictionaryEntries();
        encryptionService.initEncryption();

        backendFilterInitializerService.updateMessageFilters();

        if (completeInitialization) {
            harmonyInitialAdminAccount.provision();
            pModeInitializer.initializePModeIfNotPresent();
        }

        initializePluginsWithLockIfNeeded();

        LOG.info("Finished executing in synchronized mode");
    }

    private void initializePluginsWithLockIfNeeded() {
        LOG.info("Initializing plugins in synchronized mode");

        final List<PluginInitializer> pluginInitializers = pluginInitializerProvider.getPluginInitializersForEnabledPlugins();
        for (PluginInitializer pluginInitializer : pluginInitializers) {
            try {
                LOG.info("Initializing plugin [{}] in synchronized mode", pluginInitializer.getName());
                pluginInitializer.initializeWithLockIfNeeded();
                LOG.info("Finished initializing plugin [{}] in synchronized mode", pluginInitializer.getName());
            } catch (Exception e) {
                if (HarmonyEncryptionKeyException.isPresentIn(e)) {
                    throw new HarmonyEncryptionKeyException(String.format(
                            "The property-encryption key could not be settled while initializing plugin [%s]",
                            pluginInitializer.getName()), e);
                }
                LOG.error("Error executing plugin initializer [{}] with lock", pluginInitializer.getName(), e);
            }
        }

        LOG.info("Finished initializing plugins in synchronized mode");
    }

    /**
     * Method executed in a parallel/not sync mode (in any environment)
     * Add code that does not need to be executed with regard to other nodes in the cluster
     */
    protected void executeNonSynchronized(boolean completeInitialization) {
        LOG.info("Executing in non-synchronized mode");

        domibusPropertyValidatorService.enforceValidation();
        routingService.initialize();
        gatewayConfigurationValidator.validateConfiguration();
        backendConnectorService.ensureValidConfiguration();

        jmsQueueCountSetScheduler.initialize();
        payloadPersistence.initializePayloadPersistence();

        eArchiveFileStorageProvider.initialize();

        initializePluginsNonSynchronized();

        if (completeInitialization) {
            messageListenerContainerInitializer.initialize();
            //this is added on purpose in the non-synchronized area; the initialize method has a more complex logic to decide if it executes in synchronized way
            domibusQuartzStarter.initialize();
        }

        publishMshEndpoint();

        checkSaajSettings();

        LOG.info("Finished executing in non-synchronized mode");
    }

    private void checkSaajSettings() {
        if (LOG.isInfoEnabled()) {
            String saajMetaFactory = System.getProperty("jakarta.xml.soap.SAAJMetaFactory");
            LOG.info("System property jakarta.xml.soap.SAAJMetaFactory=[{}]", saajMetaFactory);
        }
    }

    protected void publishMshEndpoint() {
        if (mshEndpoint.isPublished()) {
            LOG.info("The /msh endpoint is already published");
            return;
        }

        LOG.info("Publishing the /msh endpoint");
        mshEndpoint.publish("/msh");
    }

    private void initializePluginsNonSynchronized() {
        LOG.info("Initializing plugins in non-synchronized mode");

        final List<PluginInitializer> pluginInitializers = pluginInitializerProvider.getPluginInitializersForEnabledPlugins();
        for (PluginInitializer pluginInitializer : pluginInitializers) {
            try {
                LOG.info("Initializing plugin [{}] in non-synchronized mode", pluginInitializer.getName());
                pluginInitializer.initializeNonSynchronized();
                LOG.info("Finished initializing plugin [{}] in non-synchronized mode", pluginInitializer.getName());
            } catch (Exception e) {
                LOG.error("Error executing plugin initializer [{}]", pluginInitializer.getName(), e);
            }
        }
        LOG.info("Finished initializing plugins in non-synchronized mode");
    }

    protected void executeWithLock(Runnable task) {
        LOG.info("Executing task [{}] with lock", task);

        ExecutorExceptionHandler errorHandler = (exception) -> {
            // three outcomes this handler may not warn away. A custody failure of the
            // property-encryption key leaves the node unable to serve, a PMode configuration the
            // start could not re-establish leaves it serving one nobody can account for, and a wait
            // that timed out or was interrupted leaves the initialization's outcome unknown while
            // its worker may still be running, which is not the same as knowing it succeeded
            if (HarmonyEncryptionKeyException.isPresentIn(exception)) {
                throw new HarmonyEncryptionKeyException(
                        "The property-encryption key could not be settled during initialization", exception);
            }
            if (HarmonyPModeRecoveryException.isPresentIn(exception)) {
                throw new HarmonyPModeRecoveryException(
                        "The PMode configuration could not be re-established during initialization", exception);
            }
            if (outcomeUnknown(exception)) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001,
                        "Domibus initialization did not report an outcome within its wait and its worker may still"
                                + " be running, so this node cannot go on to serve", exception);
            }
            LOG.warn("An error has occurred while initializing Domibus (executing task [{}]). " +
                    "This does not necessarily mean that Domibus did not start correctly. Please check the Domibus logs for more info.", task, exception);
        };
        Callable<Boolean> wrappedTask = () -> {
            task.run();
            return true;
        };
        domainTaskExecutor.executeWithLock(
                wrappedTask,
                SYNC_LOCK_KEY,
                INIT_LOCK,
                null,
                null,
                ExecutorWaitPolicy.WAIT,
                3L,
                TimeUnit.MINUTES,
                errorHandler);

        LOG.info("Finished executing task [{}] with lock", task);
    }

    /**
     * A wait that expired or was interrupted says nothing about the work it was waiting for. The
     * interrupt status, where there was one, is restored by the executor before this is reached.
     */
    private static boolean outcomeUnknown(Throwable exception) {
        return ExceptionUtils.indexOfType(exception, TimeoutException.class) != -1
                || ExceptionUtils.indexOfType(exception, InterruptedException.class) != -1;
    }

}
