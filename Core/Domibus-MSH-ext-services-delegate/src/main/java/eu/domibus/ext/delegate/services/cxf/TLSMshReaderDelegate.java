package eu.domibus.ext.delegate.services.cxf;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.ext.services.TLSMshReaderExtService;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.springframework.stereotype.Service;

/**
 * Delegate class allowing Domibus extension/plugin to use TLS configuration of Domibus.
 *
 * @author François Gautier
 * @since 5.0
 *
 */
@Service
// TODO IB EDELIVERY-14182 should change to TLSGenericReaderDelegate to be used in WSPlugin instead of TLSMshReaderDelegate
public class TLSMshReaderDelegate implements TLSMshReaderExtService {

    protected TLSMshCertificateManager tlsMshCertificateManager;

    public TLSMshReaderDelegate(TLSMshCertificateManager tlsMshCertificateManager) {
        this.tlsMshCertificateManager = tlsMshCertificateManager;
    }

    public TLSClientParameters getTlsClientParameters(String domainCode){
        return tlsMshCertificateManager.getTlsClientParameters(domainCode);
    }
}
