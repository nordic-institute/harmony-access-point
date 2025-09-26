package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.crypto.TlsMshCertificateListener;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pki.DomibusCertificateListener;
import eu.domibus.core.pmode.multitenancy.MultiDomainPModeProvider;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class DynamicDiscoveryCertificateListener implements DomibusCertificateListener, TlsMshCertificateListener {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DynamicDiscoveryCertificateListener.class);

    protected MultiDomainPModeProvider pModeProvider;

    public DynamicDiscoveryCertificateListener(MultiDomainPModeProvider pModeProvider) {
        this.pModeProvider = pModeProvider;
    }

    @Override
    public void onTlsMshTrustStoreChanged(Domain domain) {
        final DynamicDiscoveryPModeProvider dynamicDiscoveryPModeProvider = getDynamicDiscoveryPModeProvider();
        if(dynamicDiscoveryPModeProvider == null) {
            return;
        }
        dynamicDiscoveryPModeProvider.onTlsMshTrustStoreChanged();
    }

    @Override
    public void onTlsMshKeyStoreChanged(Domain domain) {
        final DynamicDiscoveryPModeProvider dynamicDiscoveryPModeProvider = getDynamicDiscoveryPModeProvider();
        if(dynamicDiscoveryPModeProvider == null) {
            return;
        }
        dynamicDiscoveryPModeProvider.onTlsMshKeyStoreChanged();
    }

    @Override
    public void onDomibusTrustStoreChanged(Domain domain) {
        final DynamicDiscoveryPModeProvider dynamicDiscoveryPModeProvider = getDynamicDiscoveryPModeProvider();
        if(dynamicDiscoveryPModeProvider == null) {
            return;
        }
        dynamicDiscoveryPModeProvider.onDomibusTrustStoreChanged();
    }

    protected DynamicDiscoveryPModeProvider getDynamicDiscoveryPModeProvider() {
        final PModeProvider currentPModeProvider = pModeProvider.getCurrentPModeProvider();
        final boolean isDynamicDiscoveryPmodeProvider = currentPModeProvider instanceof DynamicDiscoveryPModeProvider;
        if (!isDynamicDiscoveryPmodeProvider) {
            LOG.debug("Current PModeProvider is not a DynamicDiscoveryPModeProvider, no action will be taken" );
            return null;
        }
        return (DynamicDiscoveryPModeProvider) currentPModeProvider;
    }


}
