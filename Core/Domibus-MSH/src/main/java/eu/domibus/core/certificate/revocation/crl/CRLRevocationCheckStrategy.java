package eu.domibus.core.certificate.revocation.crl;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.certificate.revocation.AbstractCertificateRevocationCheckStrategy;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.util.List;

import static eu.domibus.api.cache.DomibusLocalCacheService.CRL_BY_CERT;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static eu.domibus.core.certificate.revocation.crl.CRLRevocationCheckStrategy.CRL_CERTIFICATE_REVOCATION_CHECK_STRATEGY;

@Component(CRL_CERTIFICATE_REVOCATION_CHECK_STRATEGY)
public class CRLRevocationCheckStrategy extends AbstractCertificateRevocationCheckStrategy {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(CRLRevocationCheckStrategy.class);

    public static final String CRL_CERTIFICATE_REVOCATION_CHECK_STRATEGY = "CRL";

    @Autowired
    protected CRLUtil crlUtil;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private DomibusLocalCacheService domibusLocalCacheService;


    /**
     * Extracts the CRL distribution points from the pki (if available)
     * and checks the pki revocation status against the CRLs coming from
     * the distribution points. Supports HTTP, HTTPS, FTP, File based URLs.
     *
     * @param cert the pki to be checked for revocation
     * @return true if the pki is revoked
     * @throws DomibusCertificateRevocationCheckException if the CRLs from the pki could not be retrieved
     */
    @Override
    public boolean isCertificateRevoked(X509Certificate cert) throws DomibusCertificateRevocationCheckException {
        boolean useCache = BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_CRL_BY_CERT_CACHE_ENABLED));
        if (LOG.isDebugEnabled()) {
            LOG.debug("CRL by certificate cache is [{}]", useCache ? "enabled" : "disabled");
        }
        if(useCache){
            return (Boolean) crlUtil.getCachedOrEvaluate(CRL_BY_CERT, getCertificateKey(cert), () -> isCertificateRevokedInternal(cert));
        }

        return isCertificateRevokedInternal(cert);
    }

    boolean isCertificateRevokedInternal(X509Certificate cert) {
        List<String> crlDistributionPoints = crlUtil.getCrlDistributionPoints(cert);
        String subjectDN = getSubjectDN(cert);
        LOG.debug("CRL check for certificate: [{}]", subjectDN);
        if (crlDistributionPoints == null || crlDistributionPoints.isEmpty()) {
            LOG.debug("No CRL distribution points found for certificate: [{}]", subjectDN);
            return false;
        }

        List<String> supportedCrlDistributionPoints = getSupportedRevocationAccessPoints(crlDistributionPoints);
        if (supportedCrlDistributionPoints.isEmpty()) {
            LOG.debug("No supported CRL distribution point found for certificate [{}]", subjectDN);
            return false;
        }

        for (String crlDistributionPointUrl : supportedCrlDistributionPoints) {
            try {
                // once checked, stop checking, no matter if the outcome was true or false
                return isCertificateRevoked(cert, crlDistributionPointUrl);
            } catch (DomibusCertificateRevocationCheckException ex) {
                LOG.warn("Could not check certificate against CRL url [{}]", crlDistributionPointUrl, ex);
                continue; // for clarity: continue with the next CRL url, until one usable is found
            }
        }

        throw new DomibusCertificateRevocationCheckException("Could not check certificate " + subjectDN + " against any CRL distribution point");
    }

    protected boolean isCertificateRevoked(X509Certificate cert, String crlDistributionPointURL) {
        boolean useCache = BooleanUtils.isTrue(domibusPropertyProvider.getBooleanProperty(DOMIBUS_CRL_BY_URL_CACHE_ENABLED));
        LOG.debug("CRL by url cache is [{}]", useCache ? "enabled" : "disabled");
        X509CRL crl = crlUtil.downloadCRL(crlDistributionPointURL, useCache);
        if (crl == null) {
            throw  new DomibusCertificateRevocationCheckException(String.format("The CRL couldn't be read from [%s]", crlDistributionPointURL));
        }
        LOG.debug("Downloaded CRL is [{}]", crl.getIssuerDN().getName());
        if (crl.isRevoked(cert)) {
            LOG.warn("The certificate is revoked by CRL: [{}]", crlDistributionPointURL);
            return true;
        }
        return false;
    }

    @Override
    protected List<String> getExcludedProtocolsList() {
        return domibusPropertyProvider.getCommaSeparatedPropertyValues(DOMIBUS_CERTIFICATE_CRL_EXCLUDED_PROTOCOLS);
    }

    @Override
    public void resetAndClearCache() {
        super.resetAndClearCache();
        LOG.debug("Clearing supported CRL cache");
        this.domibusLocalCacheService.clearCache(CRL_BY_CERT);
    }

}
