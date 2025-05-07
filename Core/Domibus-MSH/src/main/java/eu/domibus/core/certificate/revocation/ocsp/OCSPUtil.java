package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.core.certificate.revocation.DomibusCertificateRevocationCheckException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.DEROctetString;
import org.bouncycastle.asn1.ocsp.OCSPObjectIdentifiers;
import org.bouncycastle.asn1.x509.AccessDescription;
import org.bouncycastle.asn1.x509.AuthorityInformationAccess;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.Extensions;
import org.bouncycastle.cert.jcajce.JcaX509CertificateHolder;
import org.bouncycastle.cert.ocsp.*;
import org.bouncycastle.operator.ContentVerifierProvider;
import org.bouncycastle.operator.DigestCalculatorProvider;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * @author G. Maier
 * @since 5.2
 */
@Service
public class OCSPUtil {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(OCSPUtil.class);

    public List<AccessDescription> getAIAExtensionAccessDescriptions(X509Certificate cert) {
        byte[] authInfoAccessExtensionValue = cert.getExtensionValue(Extension.authorityInfoAccess.getId());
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
     * @param issuerCertificate
     * @param ocspUrl
     * @return false if the OCSP response is "good"; true is the response "revoked"; DomibusCRLException is thrown if the response is "unknown" or another value
     * @throws OCSPException
     * @throws CertificateEncodingException
     * @throws IOException
     * @throws OperatorCreationException
     */
    public boolean isCertificateRevoked (X509Certificate certificateToCheck, X509Certificate issuerCertificate, String ocspUrl)
            throws OCSPException, CertificateEncodingException, IOException, OperatorCreationException {

        OCSPResp ocspResponse = checkOCSP(certificateToCheck, issuerCertificate, ocspUrl);
        CertificateStatus status = getCertificateStatus(ocspResponse, certificateToCheck, issuerCertificate);
        if (status == null) {
            LOG.info("Certificate Status is Not Revoked");
            return false;
        } else if (status instanceof RevokedStatus) {
            RevokedStatus revoked = (RevokedStatus) status;
            Date revocationTime = revoked.getRevocationTime();
            LOG.info("Certificate Status is Revoked, revocation Time [{}]", revocationTime);
        } else if (status instanceof UnknownStatus) {
            throw new DomibusCertificateRevocationCheckException("Certificate Status is Unknown");
        }
        throw new DomibusCertificateRevocationCheckException("Unexpected certificate revocation status response from the OCSP");
    }

    private OCSPResp checkOCSP(X509Certificate certToCheck, X509Certificate issuerCert, String ocspUrl)
            throws IOException, OCSPException, CertificateEncodingException, OperatorCreationException {
        OCSPReq request = generateOcspRequest(certToCheck, issuerCert);
        byte[] encodedRequest = request.getEncoded();

        URL url = new URL(ocspUrl);
        HttpURLConnection con = (HttpURLConnection) url.openConnection();
        con.setRequestProperty("Content-Type", "application/ocsp-request");
        con.setRequestProperty("Accept", "application/ocsp-response");
        con.setDoOutput(true);
        try (OutputStream outputStream = con.getOutputStream()) {
            outputStream.write(encodedRequest);
        }

        try (InputStream inputStream = con.getInputStream()) {
            byte[] responseBytes = inputStream.readAllBytes();
            return new OCSPResp(responseBytes);
        }
    }

    private OCSPReq generateOcspRequest(X509Certificate certToCheck, X509Certificate issuerCert)
            throws OperatorCreationException, CertificateEncodingException, OCSPException {

        LOG.debug("Building OCSP request...");
        OCSPReqBuilder ocspReqBuilder = new OCSPReqBuilder();

        LOG.debug("Adding certificate ID to the request");
        DigestCalculatorProvider digCalcProv = new JcaDigestCalculatorProviderBuilder().build();
        CertificateID certId = new CertificateID(
                digCalcProv.get(CertificateID.HASH_SHA1),
                new JcaX509CertificateHolder(issuerCert),
                certToCheck.getSerialNumber()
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

    private CertificateStatus getCertificateStatus(OCSPResp ocspResponse, X509Certificate certToCheck, X509Certificate issuerCert) throws OCSPException, OperatorCreationException, CertificateEncodingException {

        if (ocspResponse.getStatus() != OCSPResp.SUCCESSFUL) {
            throw new DomibusCertificateRevocationCheckException("OCSP response error: " + ocspResponse.getStatus());
        }

        BasicOCSPResp basicResponse = (BasicOCSPResp) ocspResponse.getResponseObject();

        LOG.debug("Verifying the OCSP response...");
        ContentVerifierProvider verifierProvider = new JcaContentVerifierProviderBuilder()
                .setProvider("BC")
                .build(issuerCert);

        if (!basicResponse.isSignatureValid(verifierProvider)) {
            throw new DomibusCertificateRevocationCheckException("OCSP Response signature verification failed");
        }

        LOG.debug("Getting certificate status...");
        DigestCalculatorProvider digCalcProv = new JcaDigestCalculatorProviderBuilder().build();
        CertificateID certId = new CertificateID(
                digCalcProv.get(CertificateID.HASH_SHA1),
                new JcaX509CertificateHolder(issuerCert),
                certToCheck.getSerialNumber()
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
