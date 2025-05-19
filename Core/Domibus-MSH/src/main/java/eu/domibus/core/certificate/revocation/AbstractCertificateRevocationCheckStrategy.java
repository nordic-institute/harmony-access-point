package eu.domibus.core.certificate.revocation;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;

import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Created by Cosmin Baciu on 07-Jul-16.
 */
public abstract class AbstractCertificateRevocationCheckStrategy {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractCertificateRevocationCheckStrategy.class);
    private volatile List<String> supportedCrlProtocols;

    private Object supportedCrlProtocolsLock = new Object();

    /**
     * @param cert the pki to be checked for revocation
     * @return true if the pki is revoked
     * @throws DomibusCertificateRevocationCheckException if the CRLs from the pki could not be retrieved
     */
    public abstract boolean isCertificateRevoked(X509Certificate cert) throws DomibusCertificateRevocationCheckException;

    /**
     * Reset and clear cache
     */
    public void resetAndClearCache() {
        LOG.debug("Clearing supported protocols");
        this.supportedCrlProtocols = null;
    }

    /**
     * @return the access protocols that are not allowed for retrieving the certificate revocation information
     */
    protected abstract List<String> getExcludedProtocolsList();

    protected String getCertificateKey(X509Certificate cert) {
        if(cert == null){
            return "";
        }
        return String.format("[%s][%s]", cert.getIssuerX500Principal().getName(), cert.getSerialNumber());
    }

    protected String getSubjectDN(X509Certificate cert) {
        if (cert != null && cert.getSubjectDN() != null) {
            return cert.getSubjectDN().getName();
        }
        return null;
    }

    public List<String> getSupportedRevocationAccessPoints(List<String> revocationCheckUrls) {
        if (CollectionUtils.isEmpty(revocationCheckUrls)) {
            LOG.debug("No supported revocation check URLs found");
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String url : revocationCheckUrls) {
            if (isURLSupported(url)) {
                result.add(url);
            } else {
                LOG.debug("The protocol of the revocation endpoint URL is not supported: [{}]", url);
            }
        }
        LOG.debug("Supported revocation check URL(s): {}", result);
        return result;
    }

    protected boolean isURLSupported(final String url) {
        if (!RevocationCheckUrlType.isURLSupported(url)) {
            return false;
        }
        return getSupportedAccessProtocols().stream()
                .anyMatch(supportedProtocol -> url.toLowerCase().startsWith(supportedProtocol));
    }

    private List<String> getSupportedAccessProtocols() {
        if (supportedCrlProtocols == null) {
            synchronized (supportedCrlProtocolsLock) {
                if (supportedCrlProtocols == null) {
                    List<String> list = Arrays.stream(RevocationCheckUrlType.values())
                            .map(RevocationCheckUrlType::getPrefix)
                            .collect(Collectors.toList());
                    final List<String> excludedProtocolsList = getExcludedProtocolsList();
                    List<String> excluded = excludedProtocolsList.stream().map(p -> p.trim() + "://").collect(Collectors.toList());
                    list.removeAll(excluded);
                    supportedCrlProtocols = list;
                }
            }
        }
        return supportedCrlProtocols;
    }
}
