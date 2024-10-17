package eu.domibus.ext.delegate.services.cxf;

import eu.domibus.api.crypto.TLSCertificateManager;
import eu.domibus.ext.services.TLSReaderExtService;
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
public class TLSReaderDelegate implements TLSReaderExtService {

    protected TLSCertificateManager tlsCertificateManager;

    public TLSReaderDelegate(TLSCertificateManager tlsCertificateManager) {
        this.tlsCertificateManager = tlsCertificateManager;
    }

    public TLSClientParameters getTlsClientParameters(String domainCode){
        return tlsCertificateManager.getTlsClientParameters(domainCode);
    }

}
