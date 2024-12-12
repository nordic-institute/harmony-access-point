package eu.domibus.core.crypto;

import eu.domibus.api.security.SecurityProfileConfiguration;
import org.apache.wss4j.common.ConfigurationConstants;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILE;

@Service
public class SecurityProfileHelper {

    public String getSecurityProfilePropertyName(String propertySuffix, String securityProfileCode) {
        return getSecurityProfilePropertyNamePrefix(securityProfileCode) + "." + propertySuffix;

    }

    private String getSecurityProfilePropertyNamePrefix(String securityProfileCode) {
        return DOMIBUS_SECURITY_PROFILE + "." + securityProfileCode;
    }

    public Map<String, Object> getIncomingSecurityConfigurationAsMap(SecurityProfileConfiguration securityProfileConfiguration) {
        Map<String, Object> result = new HashMap<>();

        final boolean signatureEnabled = securityProfileConfiguration.isSignatureEnabled();
        final boolean encryptionEnabled = securityProfileConfiguration.isEncryptionEnabled();
        result.put(ConfigurationConstants.ACTION, getSecurityActions(signatureEnabled, encryptionEnabled));

        if (signatureEnabled) {
            //TODO make sure the values are null if they are not set in domibus.properties
            result.put(ConfigurationConstants.SIG_ALGO, securityProfileConfiguration.getSignatureInSignatureAlgorithm());
            result.put(ConfigurationConstants.SIG_DIGEST_ALGO, securityProfileConfiguration.getSignatureInDigestAlgorithm());
        }

        if (encryptionEnabled) {
            //TODO make sure the values are null if they are not set in domibus.properties

            result.put(ConfigurationConstants.ENC_SYM_ALGO, securityProfileConfiguration.getEncryptionInSymAlgorithm());
            result.put(ConfigurationConstants.ENC_KEY_ID, securityProfileConfiguration.getEncryptionOutKeyIdentifier());
            result.put(ConfigurationConstants.ENCRYPTION_PARTS, securityProfileConfiguration.getEncryptionOutEncryptionParts());

            result.put(ConfigurationConstants.ENC_KEY_TRANSPORT, securityProfileConfiguration.getEncryptionInKeyTransportAlgorithm());

            //start RSA or similar
            result.put(ConfigurationConstants.ENC_MGF_ALGO, securityProfileConfiguration.getEncryptionInMGFAlgorithm());
            result.put(ConfigurationConstants.ENC_DIGEST_ALGO, securityProfileConfiguration.getEncryptionInDigestAlgorithm());
            //end RSA

            //start - for x25519 use the following; uncomment when upgrading to the latest CXF version
//            result.put(ConfigurationConstants.ENC_KEY_AGREEMENT_METHOD, keyAgreementMethod);
//            result.put(ConfigurationConstants.ENC_KEY_DERIVATION_FUNCTION, keyDerivationFunction);
            //end - for x25519
        }
        return result;
    }

    public Map<String, Object> getOutgoingSecurityConfigurationAsMap(SecurityProfileConfiguration securityProfileConfiguration) {
        Map<String, Object> result = new HashMap<>();

        final boolean signatureEnabled = securityProfileConfiguration.isSignatureEnabled();
        final boolean encryptionEnabled = securityProfileConfiguration.isEncryptionEnabled();
        result.put(ConfigurationConstants.ACTION, getSecurityActions(signatureEnabled, encryptionEnabled));

        //TODO
        //result.put(WSHandlerConstants.USE_SINGLE_CERTIFICATE, "false");//uncomment to use PKIPath

        //TODO check if this is needed
//        result.put(ConfigurationConstants.USER, signAlias);
        // ------------------------------------------
        // encryption configuration
//        outProperties.put(ConfigurationConstants.ENCRYPTION_USER, encAlias);

        if (signatureEnabled) {
            result.put(ConfigurationConstants.SIG_ALGO, securityProfileConfiguration.getSignatureOutSignatureAlgorithm());
            result.put(ConfigurationConstants.SIG_KEY_ID, securityProfileConfiguration.getSignatureOutKeyIdentifier());
            result.put(ConfigurationConstants.SIGNATURE_PARTS, securityProfileConfiguration.getSignatureOutSignedParts());
            result.put(ConfigurationConstants.SIG_DIGEST_ALGO, securityProfileConfiguration.getSignatureOutDigestAlgorithm());
        }

        if (encryptionEnabled) {
            result.put(ConfigurationConstants.ENC_SYM_ALGO, securityProfileConfiguration.getEncryptionOutSymAlgorithm());
            result.put(ConfigurationConstants.ENC_KEY_ID, securityProfileConfiguration.getEncryptionOutKeyIdentifier());
            result.put(ConfigurationConstants.ENCRYPTION_PARTS, securityProfileConfiguration.getEncryptionOutEncryptionParts());

            result.put(ConfigurationConstants.ENC_KEY_TRANSPORT, securityProfileConfiguration.getEncryptionOutKeyTransportAlgorithm());

            //start RSA or similar
            result.put(ConfigurationConstants.ENC_MGF_ALGO, securityProfileConfiguration.getEncryptionOutMGFAlgorithm());
            result.put(ConfigurationConstants.ENC_DIGEST_ALGO, securityProfileConfiguration.getEncryptionOutDigestAlgorithm());
            //end RSA

            //start - for x25519 use the following; uncomment when upgrading to the latest CXF version
//            result.put(ConfigurationConstants.ENC_KEY_AGREEMENT_METHOD, keyAgreementMethod);
//            result.put(ConfigurationConstants.ENC_KEY_DERIVATION_FUNCTION, keyDerivationFunction);
            //end - for x25519
        }

        return result;
    }

    public String getSecurityActions(boolean signatureEnabled, boolean encryptionEnable) {
        String result = "";
        if (signatureEnabled) {
            result += ConfigurationConstants.SIGNATURE;
        }
        if (encryptionEnable) {
            result += " " + ConfigurationConstants.ENCRYPTION;
        }
        return result;
    }
}
