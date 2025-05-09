package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.core.certificate.revocation.AbstractCertificateRevocationCheckStrategy;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.cert.ocsp.OCSPException;
import org.bouncycastle.operator.OperatorCreationException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author G. Maier
 * @since 5.2
 */
@Component(OCSPRevocationCheckStrategy.OCSP_CERTIFICATE_REVOCATION_CHECK_STRATEGY)
public class OCSPRevocationCheckStrategy extends AbstractCertificateRevocationCheckStrategy {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(OCSPRevocationCheckStrategy.class);

    protected static final String OCSP_CERTIFICATE_REVOCATION_CHECK_STRATEGY = "OCSP";

    private final OCSPUtil ocspUtil;

    public OCSPRevocationCheckStrategy(OCSPUtil ocspUtil) {
        this.ocspUtil = ocspUtil;
    }

    @Override
    public boolean isCertificateRevoked(X509Certificate cert) throws DomibusCertificateRevocationCheckException {
        List<AccessDescription> aiaExtensionAccessDescriptions = ocspUtil.getAIAExtensionAccessDescriptions(cert);
        LOG.debug("OCSP check for certificate: [{}]", getSubjectDN(cert));
        if (CollectionUtils.isEmpty(aiaExtensionAccessDescriptions)) {
            LOG.debug("No OCSP access locations found for certificate: [{}]", getSubjectDN(cert));
            return false;
        }

        List<String> aiaAccessPoints = aiaExtensionAccessDescriptions.stream()
                .map(AccessDescription::getAccessLocation)
                .map(GeneralName::getName)
                .map(ASN1Encodable::toString)
                .collect(Collectors.toList());

        List<String> supportedRevocationAccessPoints = getSupportedRevocationAccessPoints(aiaAccessPoints);
        if (supportedRevocationAccessPoints.isEmpty()) {
            LOG.debug("No supported OCSP distribution point found for certificate " + getSubjectDN(cert));
            return false;
        }

        for (String accessPointUrl : supportedRevocationAccessPoints) {
            try {
                // once checked, stop checking, no matter if the outcome was true or false
                return isCertificateRevoked(cert, accessPointUrl);
            } catch (DomibusCertificateRevocationCheckException ex) {
                LOG.warn("Could not check certificate against OCSP url [{}]", accessPointUrl, ex);
                continue; // for clarity: continue with the next OCSP url, until one usable is found
            }
        }

        throw new DomibusCertificateRevocationCheckException("Could not check certificate " + getSubjectDN(cert) + " against any CRL distribution point");
    }

    private boolean isCertificateRevoked(X509Certificate cert, String accessPointUrl) {
        try {
            ocspUtil.isCertificateRevoked(cert, null, accessPointUrl);              //todo: obtaining the issuer certificate from the truststore vs certificate chain?
        } catch (OCSPException | CertificateEncodingException | IOException | OperatorCreationException e) {
            throw new DomibusCertificateRevocationCheckException(e);
        }
        return false;
    }

    @Override
    protected List<String> getExcludedProtocolsList() {
        return Collections.emptyList();
    }
}
