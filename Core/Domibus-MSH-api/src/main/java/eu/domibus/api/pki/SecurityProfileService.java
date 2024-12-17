package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.security.*;
import org.w3c.dom.Node;

import java.util.List;

/**
 * Provides services needed by the Security Profiles feature
 *
 * @author Lucian FURCA
 * @since 5.2
 */
public interface SecurityProfileService {


    /**
     * Creates the certificate alias in the form: partyName_securityProfile_certificatePurpose if security profiles are configured.
     * If no security profiles are configured then the alias consists only of the partyName, this being considered as a legacy alias
     *
     * @param partyName the party name
     * @param securityProfileConfiguration the configured security profile, or null if no security profile is configured
     * @param certificatePurpose can be SIGN, ENCRYPT, DECRYPT
     * @return the alias created as described above
     */
    String getCertificateAliasForPurpose(String partyName, SecurityProfileConfiguration securityProfileConfiguration, CertificatePurpose certificatePurpose);

    CertificatePurpose extractCertificatePurpose(String alias);

    SecurityProfile extractSecurityProfile(List<SecurityProfile> securityProfiles, String alias);

    /**
     * Retrieves the Security Profile based on the Signature and Encryption Algorithms from the SoapMessage
     *
     * @param securityProfileMetadata the signature and encryption details from the message
     * @throws SecurityProfileException is thrown when the signature algorithm and encryption algorithm do not match with a security profile
     * @return the determined Security Profile
     */
    SecurityProfile getSecurityProfileBasedOnWSSecurityMetadata(SecurityProfileMetadata securityProfileMetadata) throws SecurityProfileException;

    /**
     * Retrieves the Security Profile Metadata from the security header node of the cxf SoapMessage. The SecurityProfile inside
     * the SecurityProfileMetadata returned object is null and will be set at a later point in time
     *
     * @param soapSecurityHeader the Node representing the security header
     * @throws SecurityProfileException is thrown when the signature algorithm and encryption algorithm do not match with a security profile
     * @return the determined Security Profile metadata
     */
    SecurityProfileMetadata getSecurityProfileMetadata(Node soapSecurityHeader) throws SecurityProfileException;

    /**
     * Returns true if a keystore legacy alias is defined in the properties file
     *
     * @return true if a keystore legacy alias is defined in the properties file
     */
    Boolean isLegacySingleAliasKeystoreDefined();

    /**
     * Returns the highest ranking Security Profile defined in the domibus.security.profile.order list property
     *
     * @throws SecurityProfileException - if none of the Security Profiles from the order list property is defined
     *
     * @return the highest ranking Security Profile defined in the domibus.security.profile.order list
     */
    SecurityProfile getTheHighestRankingDefinedSecurityProfile(List<SecurityProfile> definedSecurityProfilesList,
                                                               List<SecurityProfile> securityProfilesOrderList) throws SecurityProfileException;

}
