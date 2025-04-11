package eu.domibus.core.pmode.provider.dynamicdiscovery;

import eu.domibus.api.pki.CertificateService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.dynamicdiscovery.core.security.ISMPCertificateValidator;
import eu.europa.ec.dynamicdiscovery.core.security.SignatureValidationContext;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.wss4j.common.crypto.Merlin;
import org.apache.wss4j.common.ext.WSSecurityException;

import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @author idragusa
 * @since 4.1
 *
 * Provide our own certificate validator to be used by the DDC client for SMP certificate validations.
 * The default DDC certificate validator does not have a way to configure the proxy for CRL verifications.
 */
public class DomibusCertificateValidator extends Merlin implements ISMPCertificateValidator {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusCertificateValidator.class);
    protected CertificateService certificateService;

    private Pattern subjectRegularExpressionPattern;
    private List<String> allowedCertificatePolicyOIDs;

    public DomibusCertificateValidator(CertificateService certificateService, KeyStore trustStore, String subjectRegularExpression, List<String> allowedCertificatePolicyOIDs) {
        this.certificateService = certificateService;

        if (!StringUtils.isEmpty(subjectRegularExpression)) {
            this.subjectRegularExpressionPattern = Pattern.compile(subjectRegularExpression);
        } else {
            this.subjectRegularExpressionPattern = Pattern.compile(".*");
        }
        this.allowedCertificatePolicyOIDs = allowedCertificatePolicyOIDs;
        // init Merlin just with truststore.
        setTrustStore(trustStore);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void validateSMPCertificate(X509Certificate certificate) throws CertificateException {
        validateSMPCertificate(certificate, null);
    }

    /**
     * Method used by OASIS Dynamic discovery client for certificate verification
     *
     * @param certificate
     * @throws CertificateException
     */
    @Override
    public void validateSMPCertificate(X509Certificate certificate, SignatureValidationContext context) throws CertificateException {
        // if cvs is null, use default strategy TRUSTSTORE
        SignatureValidationContext.CertificateValidationStrategy certificateValidationStrategy =
                Optional.ofNullable(context).map(SignatureValidationContext::getCertificateValidationStrategy)
                        .orElse(SignatureValidationContext.CertificateValidationStrategy.TRUSTSTORE);

        switch (certificateValidationStrategy) {
            case TRUSTSTORE:
                validateTruststore(certificate);
                break;
            case TRUSTED_CERTIFICATES:
                validateCertificateWithTrustedList(certificate, context.getTrustedCertificates());
                break;
            case CERTIFICATE_SUBJECT_VALIDATION_AND_TRUSTSTORE:
                validateCertificateSubjectAndTruststore(certificate, context.getCertificateUID());
                break;
        }
    }

    private void validateTruststore(X509Certificate certificate) throws CertificateException {
        String subjectName = getSubjectDN(certificate);
        LOG.debug("Validating certificate validity and trust: [{}]", subjectName);

        // validate
        if (!certificateService.isCertificateValid(certificate)) {
            throw new CertificateException("Lookup certificate validator failed for " + subjectName);
        }

        // is certificate trusted
        try {
            // user Merlin trust implementation to check if we trust the certificate
            // because domibus has custom proxy implementation
            // the crl list is verified separately
            verifyTrust(certificate);
        } catch (WSSecurityException ex) {
            throw new CertificateException("Certificate is not trusted: " + subjectName, ex);
        }

        // verify the chain CRL
        if (!verifyCertificateChain(certificate)) {
            throw new CertificateException("Lookup certificate validator failed for " + subjectName + ". The certificate chain is not valid");
        }

        LOG.debug("The certificate is valid and trusted: [{}]", subjectName);
    }

    private void validateCertificateWithTrustedList(X509Certificate certificate, List<X509Certificate> certificateList) throws CertificateException {
        if (certificateList == null || certificateList.isEmpty()) {
            throw new CertificateException("Trusted certificate list is empty!");
        }

        String subjectName = getSubjectDN(certificate);
        LOG.debug("Validating certificate [{}] with trusted list [{}] ", subjectName, certificateList.stream().map(this::getSubjectDN).collect(Collectors.toSet()));

        if (!certificateList.contains(certificate)) {
            throw new CertificateException("Provided certificate list does not contain trusted leaf certificate for [" + subjectName + "]");
        }
    }

    private void validateCertificateSubjectAndTruststore(X509Certificate certificate, String certificateUUID) throws CertificateException{
        String subjectName = getSubjectDN(certificate);
        LOG.debug("Validate certificate [{}].", subjectName);

        // is certificate trusted
        try {
            // user Merlin trust implementation to check if we trust the certificate
            // because domibus has custom proxy implementation
            // the crl list is verified separately
            verifyTrust(certificate);
        } catch (WSSecurityException ex) {
            throw new CertificateException("Certificate is not trusted: " + subjectName, ex);
        }

        // validate certificate subject match
        if (StringUtils.isBlank(certificateUUID)) {
            throw new CertificateException("Certificate UID is null!");
        }
        if (!certificateUUID.equals(subjectName)) {
            throw new CertificateException("Certificate UID [" + certificateUUID + "] does not match the certificate subject [" + subjectName + "]");
        }

        LOG.debug("Certificate subject UID [{}] matches the provided certificate subject",  certificateUUID);
    }

    /**
     * Method verifies if certificate is trusted. Input for verifications are
     * truststore and subject regular expression, Method does not verify CRL
     * <p>
     * for tge chain
     *
     * @param certificate
     * @throws WSSecurityException
     */
    protected void verifyTrust(X509Certificate certificate) throws WSSecurityException {
        super.verifyTrust(new X509Certificate[] { certificate },
                false, Collections.singleton(subjectRegularExpressionPattern));
    }

    /**
     * Methods validates the certificate chain. For that to happen the certificate itself or partent/direct issuer
     * certificate must be present in truststore
     *
     * @param cert
     * @throws CertificateException
     */
    protected boolean verifyCertificateChain(X509Certificate cert) throws CertificateException {
        String subjectDN = getSubjectDN(cert);
        LOG.debug("Verify certificate chain for certificate [{}]", subjectDN);
        String alias;
        try {
            alias = getTrustStore().getCertificateAlias(cert);
            if (StringUtils.isEmpty(alias)) {
                LOG.debug("Certificate with subject [{}] was not found in truststore. Search for the Issuer alias.", subjectDN);
                alias = getParentAliasFromTruststore(cert);
            }
        } catch (KeyStoreException e) {
            throw new CertificateException("Error occurred while reading the truststore for " + getSubjectDN(cert), e);
        }
        LOG.debug("Verify certificate chain for certificate [{}] starting with alias [{}].", subjectDN, alias);
        return certificateService.isCertificateChainValid(truststore, alias);
    }

    /**
     * Method returns alias for parent certificate
     *
     * @param cert
     * @return String - alias for parent certificate
     * @throws CertificateException
     * @throws KeyStoreException
     */
    public String getParentAliasFromTruststore(X509Certificate cert) throws CertificateException, KeyStoreException {
        // search certificate issuer
        String issuerString = getIssuerDN(cert);
        Object subjectRDN = this.createBCX509Name(issuerString);

        Enumeration<String> aliasesEnum = getTrustStore().aliases();
        while (aliasesEnum.hasMoreElements()) {
            String alias = aliasesEnum.nextElement();
            Certificate candidate = getTrustStore().getCertificate(alias);
            if (!(candidate instanceof X509Certificate)) {
                continue;
            }

            X509Certificate issuer = (X509Certificate) candidate;
            if (verifyIssuer(cert, subjectRDN, issuer)) {
                LOG.debug("Subject certificate match found using keystore alias {}", alias);
                return alias;
            }
        }
        LOG.debug("Certificate with subject [{}] not found in truststore", issuerString);
        return null;
    }

    /**
     * Override Merlin createPKIXParameters to enable certificate policy OIDs validation
     *
     * @param trustAnchors     - trust anchors from the truststore
     * @param enableRevocation - enable revocation list validation by Merlin
     * @return the PKIXParameters for path validation
     * @throws InvalidAlgorithmParameterException
     */
    protected PKIXParameters createPKIXParameters(
            Set<TrustAnchor> trustAnchors, boolean enableRevocation
    ) throws InvalidAlgorithmParameterException {
        PKIXParameters param = super.createPKIXParameters(trustAnchors, enableRevocation);
        if (!allowedCertificatePolicyOIDs.isEmpty()) {
            LOG.debug("Set allowed certificate policies [{}]", allowedCertificatePolicyOIDs);
            param.setInitialPolicies(new HashSet<>(allowedCertificatePolicyOIDs));
            param.setExplicitPolicyRequired(true);
        }
        return param;
    }

    /**
     * Method verifies if  issuer has the same subject as certificate issuer and also if
     * certificate is signed by issuer.
     *
     * @param certificate
     * @param subjectRDN
     * @param issuer
     * @throws CertificateException
     */
    protected boolean verifyIssuer(X509Certificate certificate, Object subjectRDN, X509Certificate issuer) throws CertificateException {
        String certificateName = getSubjectDN(certificate);
        String issuerName = getSubjectDN(issuer);

        Object issuerBCX509Name = this.createBCX509Name(issuerName);
        if (!subjectRDN.equals(issuerBCX509Name)) {
            LOG.trace("Certificate issuer [{}] does not not match [{}].", subjectRDN, issuerBCX509Name);
            return false;
        }

        if (!isSignedBy(certificate, issuer)) {
            LOG.trace("Certificate [{}] is not signed by [{}].", certificateName, issuerName);
            return false;
        }

        LOG.debug("Certificate [{}] has matching issuer [{}].", certificateName, issuerName);
        return true;
    }

    protected String getSubjectDN(X509Certificate cert) {
        if (cert != null && cert.getSubjectX500Principal() != null) {
            return cert.getSubjectX500Principal().getName();
        }
        return null;
    }

    protected String getIssuerDN(X509Certificate cert) {
        if (cert != null && cert.getIssuerX500Principal() != null) {
            return cert.getIssuerX500Principal().getName();
        }
        return null;
    }

    /**
     * Method checks if certificate "signed" is signed by certificate 'signer'
     *
     * @param signed
     * @param signer
     * @return
     * @throws CertificateException
     */
    protected boolean isSignedBy(X509Certificate signed, X509Certificate signer) throws CertificateException {
        String certificateName = getSubjectDN(signed);
        String signerName = getSubjectDN(signer);
        try {
            signed.verify(signer.getPublicKey());
            return true;
        } catch (InvalidKeyException | SignatureException exc) {
            LOG.debug("Certificate [{}] is not signed by expected issuer [{}]", certificateName, signerName);
        } catch (NoSuchAlgorithmException | NoSuchProviderException e) {
            // do not throw error and to try also other certificates
            LOG.warn("Unable to verify certificate signature [{}] for issuer certificate [{}] with reason: [{}].",
                    certificateName, signerName, ExceptionUtils.getRootCauseMessage(e));
        }
        return false;
    }
}
