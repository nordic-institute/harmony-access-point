package eu.domibus.core.ebms3;

import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.api.security.SecurityProfileMetadata;
import eu.domibus.api.security.SecurityTokenReferenceEnum;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.core.util.DomibusDomUtil;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.transform.TransformerException;

/**
 * Utility class for extracting various elements from the SoapMessage
 *
 * @author Lucian Furca
 * @since 5.2
 */
@Service
public class SoapElementsExtractorUtilImpl {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapElementsExtractorUtilImpl.class);

    public static final String ALGORITHM_ATTRIBUTE = "Algorithm";
    public static final String ENCRYPTED_KEY = "EncryptedKey";
    public static final String SIGNATURE = "Signature";
    public static final String SIGNED_INFO = "SignedInfo";
    public static final String SIGNATURE_METHOD = "SignatureMethod";


    protected final XMLUtil xmlUtil;
    protected DomibusDomUtil domibusDomUtil;
    protected SoapUtil soapUtil;


    public SoapElementsExtractorUtilImpl(XMLUtil xmlUtil, DomibusDomUtil domibusDomUtil, SoapUtil soapUtil) {
        this.xmlUtil = xmlUtil;
        this.domibusDomUtil = domibusDomUtil;
        this.soapUtil = soapUtil;
    }

    /**
     * Retrieves the Security Profile Metadata from the security header node of the cxf SoapMessage. The SecurityProfile inside
     * the SecurityProfileMetadata returned object is null and will be set at a later point in time
     *
     * @param soapSecurityHeader the Node representing the security header
     * @return the determined Security Profile metadata
     */
    public SecurityProfileMetadata extractSecurityProfileMetadata(Node soapSecurityHeader) throws SecurityProfileException {
        SecurityProfileMetadata securityProfileMetadata = new SecurityProfileMetadata();

        Element signatureElement = domibusDomUtil.getChildElementByName(soapSecurityHeader, SIGNATURE);
        Element encryptedKeyElement = domibusDomUtil.getChildElementByName(soapSecurityHeader, ENCRYPTED_KEY);
        if (signatureElement != null) {
            enrichSecurityProfileMetadataFromSignatureElement(securityProfileMetadata, signatureElement);
        }
        if (encryptedKeyElement != null) {
            enrichSecurityProfileMetadataFromEncryptedKeyElement(securityProfileMetadata, encryptedKeyElement);
        }
        return securityProfileMetadata;
    }

    private void enrichSecurityProfileMetadataFromEncryptedKeyElement(SecurityProfileMetadata securityProfileMetadata, Element encryptedKeyElement) {
        LOG.debug("Enriching security profile metadata from encrypted key element");

        final Element encryptionMethod = domibusDomUtil.getChildElementByName(encryptedKeyElement, "EncryptionMethod");
        if (encryptionMethod != null) {
            final String encryptionKeyTransportAlgorithm = encryptionMethod.getAttribute("Algorithm");
            securityProfileMetadata.encryptionKeyTransportAlgorithm(encryptionKeyTransportAlgorithm);

            final Element digestMethodElement = domibusDomUtil.getChildElementByName(encryptionMethod, "DigestMethod");
            if (digestMethodElement != null) {
                String encryptionDigestAlgorithm = digestMethodElement.getAttribute("Algorithm");
                securityProfileMetadata.encryptionDigestAlgorithm(encryptionDigestAlgorithm);
            }

            final Element mgfElement = domibusDomUtil.getChildElementByName(encryptionMethod, "MGF");
            if (mgfElement != null) {
                String encryptionMgfAlgorithm = mgfElement.getAttribute("Algorithm");
                securityProfileMetadata.encryptionMGFAlgorithm(encryptionMgfAlgorithm);
            }
        }

        final Element keyInfoElement = domibusDomUtil.getChildElementByName(encryptedKeyElement, "KeyInfo");
        if (keyInfoElement != null) {
            final Element agreementMethod = domibusDomUtil.getChildElementByName(keyInfoElement, "AgreementMethod");
            if (agreementMethod != null) {
                final String agreementMethodAlgorithm = agreementMethod.getAttribute("Algorithm");
                securityProfileMetadata.encryptionKeyAgreementMethod(agreementMethodAlgorithm);

                final Element keyDerivationMethodElement = domibusDomUtil.getChildElementByName(agreementMethod, "KeyDerivationMethod");
                if (keyDerivationMethodElement != null) {
                    final String keyDerivationMethodAlgorithm = keyDerivationMethodElement.getAttribute("Algorithm");
                    securityProfileMetadata.encryptionKeyDerivationFunction(keyDerivationMethodAlgorithm);
                }
            }
        }
    }

    private void enrichSecurityProfileMetadataFromSignatureElement(SecurityProfileMetadata securityProfileMetadata, Element signatureElement) {
        LOG.debug("Enriching security profile metadata from signature element");

        final Element signedInfoElement = domibusDomUtil.getChildElementByName(signatureElement, "SignedInfo");
        if (signedInfoElement != null) {
            final Element signatureMethodElement = domibusDomUtil.getChildElementByName(signedInfoElement, "SignatureMethod");
            if (signatureMethodElement != null) {
                final String signatureAlgorithm = signatureMethodElement.getAttribute("Algorithm");
                securityProfileMetadata.signatureSignatureAlgorithm(signatureAlgorithm);
            }
        }
        final SecurityTokenReferenceEnum signatureCertificateReferenceType = getSignatureCertificateReferenceType(signatureElement);
        securityProfileMetadata.signatureCertificateReference(signatureCertificateReferenceType);
    }

    private SecurityTokenReferenceEnum getSignatureCertificateReferenceType(Element signatureElement) {
        final Element keyInfoElement = domibusDomUtil.getChildElementByName(signatureElement, "KeyInfo");
        if (keyInfoElement == null) {
            LOG.debug("No KeyInfo element found inside ds:Signature element");
            return null;
        }
        final Element securityTokenReferenceElement = domibusDomUtil.getChildElementByName(keyInfoElement, "SecurityTokenReference");
        if (securityTokenReferenceElement == null) {
            LOG.debug("No SecurityTokenReference element found inside ds:Signature/ds:KeyInfo element");
            return null;
        }
        if (isBinarySecurityTokenReference(securityTokenReferenceElement)) {
            LOG.debug("SecurityTokenReference is of type BinarySecurityToken");
            return SecurityTokenReferenceEnum.BINARY_SECURITY_TOKEN;
        }
        if (isIssuerSerialTokenReference(securityTokenReferenceElement)) {
            LOG.debug("SecurityTokenReference is of type IssuerSerial");
            return SecurityTokenReferenceEnum.ISSUER_SERIAL;
        }
        if (isSubjectKeyIdentifierReference(securityTokenReferenceElement)) {
            LOG.debug("SecurityTokenReference is of type SubjectKeyIdentifier");
            return SecurityTokenReferenceEnum.SUBJECT_KEY_IDENTIFIER;
        }
        if (isPkiPathTokenReference(securityTokenReferenceElement)) {
            LOG.debug("SecurityTokenReference is of type X509PKIPathv1");
            return SecurityTokenReferenceEnum.PKI_PATH;
        }

        try {
            final String rawXMLMessage = soapUtil.getRawXMLMessage(securityTokenReferenceElement);
            throw new SecurityProfileException("Could not determine Security Token Reference Type from: " + rawXMLMessage);
        } catch (TransformerException e) {
            throw new SecurityProfileException("Could not determine Security Token Reference Type", e);
        }
    }

    //SKIKeyIdentifier(X509SubjectKeyIdentifier)
    private boolean isSubjectKeyIdentifierReference(Element securityTokenReferenceElement) {
        final Element keyIdentifierElement = domibusDomUtil.getChildElementByName(securityTokenReferenceElement, "KeyIdentifier");
        if (keyIdentifierElement == null) {
            LOG.debug("No KeyIdentifier element found inside ds:Signature/ds:KeyInfo/wsse:SecurityTokenReference element");
            return false;
        }
        final String valueType = keyIdentifierElement.getAttribute("ValueType");
        if ("http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509SubjectKeyIdentifier".equals(valueType)) {
            return true;
        }
        return false;
    }

    //DirectReference(BinarySecurityToken)
    private boolean isBinarySecurityTokenReference(Element securityTokenReferenceElement) {
        final Element referenceElement = domibusDomUtil.getChildElementByName(securityTokenReferenceElement, "Reference");
        if (referenceElement == null) {
            LOG.debug("No Reference element found inside ds:Signature/ds:KeyInfo/wsse:SecurityTokenReference element");
            return false;
        }
        final String valueType = referenceElement.getAttribute("ValueType");
        if ("http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509v3".equals(valueType)) {
            return true;
        }
        return false;
    }

    //IssuerSerial(X509Data/X509IssuerSerial)
    private boolean isIssuerSerialTokenReference(Element securityTokenReferenceElement) {
        final Element x509DataElement = domibusDomUtil.getChildElementByName(securityTokenReferenceElement, "X509Data");
        if (x509DataElement == null) {
            LOG.debug("No X509Data element found inside ds:Signature/ds:KeyInfo/wsse:SecurityTokenReference element");
            return false;
        }
        final Element x509IssuerSerialElement = domibusDomUtil.getChildElementByName(x509DataElement, "X509IssuerSerial");
        if (x509IssuerSerialElement != null) {
            return true;
        }
        return false;
    }

    //X509PKIPathv1
    private boolean isPkiPathTokenReference(Element securityTokenReferenceElement) {
        final Element referenceElement = domibusDomUtil.getChildElementByName(securityTokenReferenceElement, "Reference");
        if (referenceElement == null) {
            LOG.debug("No Reference element found inside ds:Signature/ds:KeyInfo/wsse:SecurityTokenReference element");
            return false;
        }
        final String valueType = referenceElement.getAttribute("ValueType");
        if ("http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-x509-token-profile-1.0#X509PKIPathv1".equals(valueType)) {
            return true;
        }
        return false;
    }
}
