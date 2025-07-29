package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.api.util.HttpUtil;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.http.Header;
import org.apache.http.message.BasicHeader;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.ocsp.OCSPObjectIdentifiers;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.AuthorityInformationAccess;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.Extensions;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;
import org.bouncycastle.cert.ocsp.*;
import org.bouncycastle.operator.DigestCalculator;
import org.bouncycastle.operator.DigestCalculatorProvider;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static eu.domibus.api.cache.DomibusLocalCacheService.OCSP_BY_CERT;

/**
 * @see eu.domibus.core.certificate.revocation.ocsp.OCSPRevocationCheckStrategy
 *
 * @author G. Maier
 * @since 5.2
 */
@Service
public class OCSPUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(OCSPUtil.class);

    private final HttpUtil httpUtil;

    public OCSPUtil(HttpUtil httpUtil) {
        this.httpUtil = httpUtil;
    }

    /**
     *
     * @param certificate
     * @return the list of <code>AIA AccessDescription</code>s of the <code>certificate</code> or an empty list if there is no AIA extension
     */
    public List<AccessDescription> getAIAExtensionAccessDescriptions(X509Certificate certificate) {
        byte[] authInfoAccessExtensionValue = certificate.getExtensionValue(Extension.authorityInfoAccess.getId());
        if (authInfoAccessExtensionValue == null) {
            LOG.debug("Certificate doesn't have an AIA extension");
            return Collections.emptyList();
        }
        DEROctetString oct;
        try (ASN1InputStream inputStream = new ASN1InputStream(new ByteArrayInputStream(authInfoAccessExtensionValue ))) {
            oct = (DEROctetString) (inputStream.readObject());
        } catch (IOException e) {
            throw new DomibusCertificateRevocationCheckException("Error while extracting the AIA extension", e);
        }
        if (oct == null) {
            LOG.debug("Certificate has an empty AIA extension");
            return Collections.emptyList();
        }
        AuthorityInformationAccess authorityInformationAccess;
        try (ASN1InputStream inputStream = new ASN1InputStream(oct.getOctets())) {
            authorityInformationAccess = AuthorityInformationAccess.getInstance(inputStream.readObject());
        } catch (IOException e) {
            throw new DomibusCertificateRevocationCheckException("Error while extracting the AIA extension", e);
        }
        if (authorityInformationAccess == null) {
            LOG.debug("Certificate has an empty AuthorityInformationAccess in the AIA extension");
            return Collections.emptyList();
        }
        AccessDescription[] accessDescriptions = authorityInformationAccess.getAccessDescriptions();
        return Arrays.asList(accessDescriptions);
    }

    /**
     *
     * @param certificateToCheck
     * @param issuerCertificate the certificate required by the OCSP responder server
     * @param ocspUrl
     * @return false if the OCSP response is "good"; true is the response "revoked"; DomibusCertificateRevocationCheckException is thrown if the response is "unknown" or another value
     * @throws OCSPException
     * @throws CertificateEncodingException
     * @throws IOException
     * @throws OperatorCreationException
     */
    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = OCSP_BY_CERT, key = "#certificateToCheck.serialNumber + #ocspUrl + #issuerCertificate.subjectX500Principal.name", condition = "#useCache")
    public boolean isCertificateRevoked(X509Certificate certificateToCheck, X509Certificate issuerCertificate, String ocspUrl, boolean useCache)
            throws OCSPException, CertificateEncodingException, IOException, OperatorCreationException, NoSuchAlgorithmException, KeyManagementException {

        if (issuerCertificate == null) {
            throw new DomibusCertificateRevocationCheckException("Cannot check OCSP without the issuer certificate");
        }

        BigInteger serialNumber = certificateToCheck.getSerialNumber();
        OCSPResp ocspResponse = checkOCSP(serialNumber, ocspUrl, issuerCertificate);
        CertificateStatus status = getCertificateStatus(ocspResponse, serialNumber, issuerCertificate);

        if (status == null) {
            LOG.debug("Certificate Status is Not Revoked");
            return false;
        }
        if (status instanceof RevokedStatus) {
            RevokedStatus revoked = (RevokedStatus) status;
            Date revocationTime = revoked.getRevocationTime();
            LOG.warn("Certificate Status is Revoked, revocation Time [{}]", revocationTime);
            return true;
        }
        if (status instanceof UnknownStatus) {
            throw new DomibusCertificateRevocationCheckException("Certificate Status is Unknown");
        }
        throw new DomibusCertificateRevocationCheckException("Unexpected certificate revocation status response from the OCSP");
    }

    private OCSPResp checkOCSP(BigInteger serialNumber, String ocspUrl, X509Certificate issuerCert)
            throws OCSPException, CertificateEncodingException, OperatorCreationException, IOException, NoSuchAlgorithmException, KeyManagementException {
        OCSPReq request = generateOcspRequest(serialNumber, issuerCert);
        byte[] encodedRequest = request.getEncoded();

        List<Header> headers = Arrays.asList(new BasicHeader("Content-Type", "application/ocsp-request"),
                new BasicHeader("Accept", "application/ocsp-response"));
        try (ByteArrayInputStream inputStream = httpUtil.postBytes(ocspUrl, headers, encodedRequest)) {
            byte[] responseBytes = inputStream.readAllBytes();
            return new OCSPResp(responseBytes);
        }
    }

    protected OCSPReq generateOcspRequest(BigInteger serialNumber, X509Certificate issuerCert)
            throws OperatorCreationException, CertificateEncodingException, OCSPException {

        LOG.debug("Building OCSP request...");
        OCSPReqBuilder ocspReqBuilder = new OCSPReqBuilder();

        LOG.debug("Adding certificate ID to the request");
        DigestCalculatorProvider digCalcProv = new JcaDigestCalculatorProviderBuilder().build();
        DigestCalculator digestCalculator = digCalcProv.get(CertificateID.HASH_SHA1);
        CertificateID certId = new CertificateID(
                digestCalculator,
                new JcaX509CertificateHolder(issuerCert),
                serialNumber
        );

        ocspReqBuilder.addRequest(certId);

        LOG.debug("Adding nonce extension to the request");     //prevent replay attacks
        BigInteger nonce = BigInteger.valueOf(System.currentTimeMillis());
        Extension ext = new Extension(
                OCSPObjectIdentifiers.id_pkix_ocsp_nonce,
                false,
                new DEROctetString(nonce.toByteArray())
        );
        ocspReqBuilder.setRequestExtensions(new Extensions(new Extension[] { ext }));

        return ocspReqBuilder.build();
    }

    protected CertificateStatus getCertificateStatus(OCSPResp ocspResponse, BigInteger serialNumber, X509Certificate issuerCert)
            throws OCSPException, OperatorCreationException, CertificateEncodingException {

        if (ocspResponse.getStatus() != OCSPResp.SUCCESSFUL) {
            throw new DomibusCertificateRevocationCheckException("OCSP response error: " + ocspResponse.getStatus());
        }

        BasicOCSPResp basicResponse = (BasicOCSPResp) ocspResponse.getResponseObject();

        LOG.debug("Getting certificate status...");
        DigestCalculatorProvider digCalcProv = new JcaDigestCalculatorProviderBuilder().build();
        CertificateID certId = new CertificateID(
                digCalcProv.get(CertificateID.HASH_SHA1),
                new JcaX509CertificateHolder(issuerCert),
                serialNumber
        );

        SingleResp[] responses = basicResponse.getResponses();
        for (SingleResp resp : responses) {
            if (resp.getCertID().equals(certId)) {
                return resp.getCertStatus();
            }
        }

        throw new DomibusCertificateRevocationCheckException("No status found for certificate");
    }
}
