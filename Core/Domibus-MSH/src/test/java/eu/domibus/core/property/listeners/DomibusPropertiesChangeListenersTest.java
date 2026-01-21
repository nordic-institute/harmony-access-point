package eu.domibus.core.property.listeners;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.payload.encryption.PayloadEncryptionService;
import eu.domibus.api.pki.MultiDomainCryptoService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.api.scheduler.DomibusScheduler;
import eu.domibus.core.crypto.TLSMshTruststorePropertyChangeListener;
import eu.domibus.common.model.configuration.Identifier;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.TLSMshTruststorePropertyChangeListener;
import eu.domibus.core.ebms3.sender.retry.SmartRetryService;
import eu.domibus.core.email.EmailDefaultService;
import eu.domibus.core.alerts.configuration.account.AccountDisabledModuleConfiguration;
import eu.domibus.core.alerts.configuration.common.AlertConfigurationService;
import eu.domibus.core.alerts.configuration.global.CommonConfigurationManager;
import eu.domibus.core.alerts.configuration.messaging.MessagingConfigurationManager;
import eu.domibus.core.alerts.model.service.ConfigurationLoader;
import eu.domibus.core.certificate.revocation.crl.CRLRevocationCheckStrategy;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.jms.MessageListenerContainerInitializer;
import eu.domibus.core.logging.cxf.DomibusLoggingEventSender;
import eu.domibus.core.message.pull.PullFrequencyHelper;
import eu.domibus.core.payload.persistence.DomibusPayloadManagerSpiProviderImpl;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.core.property.GatewayConfigurationValidator;
import eu.domibus.core.rest.validators.*;
import eu.domibus.core.scheduler.DomibusQuartzStarter;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.lang3.Strings;
import org.apache.cxf.ext.logging.LoggingFeature;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.annotation.Annotation;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 */
@ExtendWith(JMockitExtension.class)
public class DomibusPropertiesChangeListenersTest {

    public static final String DEFAULT_PARTY_ID = "domibus-blue";
    BlacklistChangeListener blacklistChangeListener;

    @Tested
    FieldBlacklistValidator fieldBlacklistValidator;

    @Tested
    ItemsBlacklistValidator itemsBlacklistValidator;

    @Tested
    ObjectBlacklistValidator objectBlacklistValidator;

    @Tested
    ObjectPropertiesMapBlacklistValidator objectPropertiesMapBlacklistValidator;

    @Tested
    ConcurrencyChangeListener concurrencyChangeListener;

    @Tested
    CronExpressionChangeListener cronExpressionChangeListener;

    @Tested
    DispatchClientChangeListener dispatchClientChangeListener;

    @Tested
    DomainTitleChangeListener domainTitleChangeListener;

    @Tested
    DynamicDiscoveryEndpointChangeListener dynamicDiscoveryEndpointChangeListener;

    @Tested
    DynamicDiscoveryClientChangeListener dynamicDiscoveryClientChangeListener;

    @Tested
    PayloadEncryptionChangeListener payloadEncryptionChangeListener;

    @Tested
    ProxyChangeListener proxyChangeListener;

    @Tested
    PullConfigurationChangeListener pullConfigurationChangeListener;

    @Tested
    SmartRetryMonitoringListener smartRetryMonitoringListener;

    @Tested
    SmartRetryChangeListener smartRetryChangeListener;

    @Tested
    StorageChangeListener storageChangeListener;

    @Tested
    AlertActiveChangeListener alertActiveChangeListener;

    @Tested
    AlertCommonConfigurationChangeListener alertCommonConfigurationChangeListener;

    @Tested
    AlertMailChangeListener alertMailChangeListener;

    @Tested
    CRLChangeListener crlChangeListener;

    @Tested
    DomibusLoggingApacheCXFChangeListener loggingApacheCXFChangeListener;

    @Tested
    @Injectable
    CorePropertyMetadataManagerImpl corePropertyMetadataManager;

    @Injectable
    DomainService domainService;

    @Injectable
    ApplicationContext applicationContext;

    @Injectable
    MessageListenerContainerInitializer messageListenerContainerInitializer;

    @Injectable
    DomibusQuartzStarter domibusQuartzStarter;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    SecurityProfileProviderImpl securityProfileProvider;

    @Injectable
    protected MultiDomainCryptoService cryptoService;

    @Injectable
    protected GatewayConfigurationValidator gatewayConfigurationValidator;

    @Injectable
    private DomibusLocalCacheService domibusLocalCacheService;

    @Injectable
    protected PModeProvider pModeProvider;

    @Injectable
    protected PayloadEncryptionService payloadEncryptionService;

    @Injectable
    protected DomibusProxyService domibusProxyService;

    @Injectable
    private PullFrequencyHelper pullFrequencyHelper;

    @Injectable
    DomibusScheduler domibusScheduler;

    @Injectable
    private EmailDefaultService emailService;

    @Injectable
    private AlertConfigurationService alertConfigurationService;

    @Injectable
    private ConfigurationLoader<AccountDisabledModuleConfiguration> pluginAccountDisabledConfigurationLoader;

    @Injectable
    MessagingConfigurationManager messagingConfigurationManager;

    @Injectable
    CRLRevocationCheckStrategy certificateRevocationCheckStrategy;

    @Injectable
    LoggingFeature loggingFeature;

    @Injectable
    DomibusLoggingEventSender loggingSender;

    @Injectable
    CommonConfigurationManager configurationManager;

    @Injectable
    DomibusConfigurationService domibusConfigurationService;

    @Injectable
    DomibusPayloadManagerSpiProviderImpl domibusPayloadManagerSpiProvider;

    @Injectable
    TLSMshCertificateManager tlsMshCertificateManager;

    @Injectable
    SmartRetryService smartRetryService;

    @Tested
    TLSMshTruststorePropertyChangeListener tlsMshTruststorePropertyChangeListener;

    @Test
    public void testPropertyChangeListeners() {
        blacklistChangeListener = new BlacklistChangeListener();

        List<BaseBlacklistValidator<? extends Annotation, ?>> blacklistValidators = Arrays.asList(
                fieldBlacklistValidator,
                itemsBlacklistValidator,
                objectBlacklistValidator,
                objectPropertiesMapBlacklistValidator
        );
        ReflectionTestUtils.setField(blacklistChangeListener, "blacklistValidators", blacklistValidators);

        DomibusPropertyChangeListener[] domibusPropertyChangeListeners = new DomibusPropertyChangeListener[]{
                blacklistChangeListener,
                concurrencyChangeListener,
                cronExpressionChangeListener,
                dispatchClientChangeListener,
                domainTitleChangeListener,
                dynamicDiscoveryEndpointChangeListener,
                dynamicDiscoveryClientChangeListener,
                payloadEncryptionChangeListener,
                proxyChangeListener,
                pullConfigurationChangeListener,
                smartRetryMonitoringListener,
                smartRetryChangeListener,
                storageChangeListener,
                crlChangeListener,
                loggingApacheCXFChangeListener,
                alertActiveChangeListener,
                alertCommonConfigurationChangeListener,
                alertMailChangeListener,
                tlsMshTruststorePropertyChangeListener,
        };

        new Expectations() {{
            pModeProvider.findAllParties();
            result = List.of(getParty());
        }};

        Map<String, DomibusPropertyMetadata> properties = corePropertyMetadataManager.getKnownProperties();

        for (String propertyName : properties.keySet()) {
            if (corePropertyMetadataManager.hasKnownProperty(propertyName)) {
                for (DomibusPropertyChangeListener listener : domibusPropertyChangeListeners) {
                    if (listener.handlesProperty(propertyName)) {
                        String testValue = testPropertyValue(propertyName);
                        listener.propertyValueChanged("default", propertyName, testValue);
                    }
                }
            }
        }

        new Verifications() {{
            pullFrequencyHelper.reset();
            payloadEncryptionService.createPayloadEncryptionKeyIfNotExists((Domain) any);
            domibusProxyService.resetProxy();
            messageListenerContainerInitializer.setConcurrency((Domain) any, anyString, anyString);
            domibusScheduler.rescheduleJob((Domain) any, anyString, anyString);
            domibusLocalCacheService.clearCache(anyString);
            pModeProvider.refresh();
            for (BaseBlacklistValidator<? extends Annotation, ?> blacklistValidator : blacklistValidators) {
                blacklistValidator.reset();
            }

            emailService.reset();
            alertConfigurationService.resetAll();

            emailService.reset();
            certificateRevocationCheckStrategy.resetAndClearCache();

            loggingFeature.setLimit(anyInt);
            loggingSender.setPrintMetadata(anyBoolean);
            loggingSender.setPrintPayload(anyBoolean);

            tlsMshCertificateManager.resetTLSTruststore();
            times = 10;
        }};
    }

    private Party getParty() {
        Party party = new Party();
        Identifier identifier = new Identifier();
        identifier.setPartyId(DEFAULT_PARTY_ID);
        party.setIdentifiers(List.of(identifier));
        return party;
    }

    private String testPropertyValue(String propertyName) {
        if(Strings.CI.endsWith(propertyName, "smart.retry.enabled")){
            return DEFAULT_PARTY_ID;
        }
        if (propertyName.endsWith("active") || propertyName.endsWith("enabled")) {
            return "true";
        } else if (propertyName.contains(".cron")) {
            return "0 0/11 * * * ?";
        } else if (propertyName.contains("concurrency") || propertyName.contains("concurency")) {
            return "10-20";
        } else {
            return "123";
        }
    }
}
