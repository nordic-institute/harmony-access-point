package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.core.certificate.revocation.AbstractCertificateRevocationCheckStrategy;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.core.certificate.revocation.RevocationCheckUrlType;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.cert.ocsp.OCSPException;
import org.bouncycastle.operator.OperatorCreationException;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import javax.security.auth.x500.X500Principal;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Enumeration;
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
    private final TLSGenericCertificateManager genericCertificateManager;

    public OCSPRevocationCheckStrategy(OCSPUtil ocspUtil, @Lazy TLSGenericCertificateManager genericCertificateManager) {
        this.ocspUtil = ocspUtil;
        this.genericCertificateManager = genericCertificateManager;
    }

    @Override
    public boolean isCertificateRevoked(X509Certificate cert) throws DomibusCertificateRevocationCheckException {
        List<AccessDescription> aiaExtensionAccessDescriptions = ocspUtil.getAIAExtensionAccessDescriptions(cert);
        String subjectDN = getSubjectDN(cert);
        LOG.debug("OCSP check for certificate: [{}]", subjectDN);
        if (CollectionUtils.isEmpty(aiaExtensionAccessDescriptions)) {
            LOG.debug("No OCSP access locations found for certificate: [{}]", subjectDN);
            return false;
        }

        X509Certificate issuerCertificate = findIssuerCertificate(cert, genericCertificateManager.getTLSGenericTruststore());
        if (issuerCertificate == null) {
            LOG.debug("Could not find the issuer certificate for certificate: [{}]", subjectDN);
            return false;
        }

        List<String> aiaAccessPoints = aiaExtensionAccessDescriptions.stream()
                .map(AccessDescription::getAccessLocation)
                .map(GeneralName::getName)
                .map(ASN1Encodable::toString)
                .collect(Collectors.toList());

        List<String> supportedRevocationAccessPoints = getSupportedRevocationAccessPoints(aiaAccessPoints);
        if (supportedRevocationAccessPoints.isEmpty()) {
            LOG.debug("No supported OCSP distribution point found for certificate [{}]", subjectDN);
            return false;
        }

        for (String accessPointUrl : supportedRevocationAccessPoints) {
            try {
                // once checked, stop checking, no matter if the outcome was true or false
                return isCertificateRevoked(cert, accessPointUrl, issuerCertificate);
            } catch (DomibusCertificateRevocationCheckException ex) {
                LOG.warn("Could not check certificate against OCSP url [{}]", accessPointUrl, ex);
                continue; // for clarity: continue with the next OCSP url, until one usable is found
            }
        }

        throw new DomibusCertificateRevocationCheckException("Could not check certificate " + subjectDN + " against any OCSP server");
    }

    private boolean isCertificateRevoked(X509Certificate cert, String accessPointUrl, X509Certificate issuerCertificate) {
        try {
            return ocspUtil.isCertificateRevoked(cert, issuerCertificate, accessPointUrl);
        } catch (OCSPException | CertificateEncodingException | IOException | OperatorCreationException |
                 NoSuchAlgorithmException | KeyManagementException e) {
            throw new DomibusCertificateRevocationCheckException(e);
        }
    }

    private X509Certificate findIssuerCertificate(X509Certificate certificate, KeyStore store) {

        X500Principal issuerRDN = certificate.getIssuerX500Principal();
        String issuerRDNName = issuerRDN.getName();
        try {

            Enumeration<String> e = store.aliases();
            while (e.hasMoreElements()) {
                String alias = e.nextElement();
                Certificate[] certs = store.getCertificateChain(alias);
                if (certs == null || certs.length == 0) {
                    Certificate cert = store.getCertificate(alias);
                    if (cert != null) {
                        certs = new Certificate[]{cert};
                    }
                }

                if (certs != null && certs.length > 0 && certs[0] instanceof X509Certificate) {
                    X509Certificate cert = (X509Certificate) certs[0];
                    X500Principal foundRDN = cert.getSubjectX500Principal();
                    String foundRDNName = foundRDN.getName();
                    if (issuerRDNName.equals(foundRDNName)) {
                        LOG.debug("Subject certificate match found using keystore alias {}", alias);
                        return cert;
                    }
                }
            }
        } catch (KeyStoreException e) {
            LOG.error("Error occurred while reading the keystore for " + getSubjectDN(certificate), e);
        }
        return null;
    }


    @Override
    protected List<String> getExcludedProtocolsList() {
        return Arrays.stream(RevocationCheckUrlType.values())
                .filter(revocationCheckUrlType -> RevocationCheckUrlType.HTTP != revocationCheckUrlType)
                .map(RevocationCheckUrlType::getPrefix)
                .collect(Collectors.toList());
    }
}
