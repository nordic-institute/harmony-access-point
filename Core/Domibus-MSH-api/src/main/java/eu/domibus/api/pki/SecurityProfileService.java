package eu.domibus.api.pki;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.PModeException;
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
     * Retrieves the security profile configuration corresponding to the security profile defaulting to RSA if the security profile code is null
     *
     * @param securityProfileCode the security profile code eg rsa
     * @throws SecurityProfileException thrown when the there is no security profile configuration for the given security profile code
     * @return the security profile configuration
     */
    SecurityProfileConfiguration getSecurityProfileConfigurationWithRSAAsDefault(Domain domain, String securityProfileCode) throws PModeException;

    /**
     * Retrieves the security profile configuration corresponding to the security profile
     *
     * @param securityProfileCode the security profile code eg rsa
     * @throws SecurityProfileException thrown when the there is no security profile configuration for the given security profile code or when the securityProfileCode is null
     * @return the security profile configuration
     */
    SecurityProfileConfiguration getSecurityProfileConfiguration(Domain domain, String securityProfileCode) throws PModeException;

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

    SecurityProfile extractSecurityProfile(Domain domain, String alias);

    /**
     * Retrieves the Security Profile based on the Signature and Encryption Algorithms from the SoapMessage
     *
     * @param signatureAlgorithm the signatureAlgorithm from the message
     * @param encryptionAlgorithm the encryptionAlgorithm from the message
     * @throws SecurityProfileException is thrown when the signature algorithm and encryption algorithm do not match with a security profile
     * @return the determined Security Profile
     */
    SecurityProfile getSecurityProfileBasedOnMessageAlgorithms(SecurityProfileMetadata securityProfileMetadata) throws SecurityProfileException;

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
     * Returns a list of Security Profiles in the priority order specified by the domibus.security.profile.order property
     *
     * @return a list of ordered Security Profiles
     */
    List<SecurityProfile> getSecurityProfilesPriorityList(Domain domain);

    SecurityProfile getSecurityProfileByName(Domain domain, String securityProfileName);

    /**
     * Returns the Security Profiles defined in the properties file
     *
     * @return the list of defined Security Profiles
     */
    List<SecurityProfile> getDefinedSecurityProfiles(Domain domain);

    /**
     * Returns the SecurityProfile for the case when multiple legs support is enabled(in PMode there are defined
     * multiple legs with the same configuration but with different Security Profiles) and in the properties file there are multiple
     * Security Profiles defined as well
     *
     * @throws SecurityProfileException thrown if no Security Profile can be determined based on the current configuration from domibus.properties
     *
     * @return the determined SecurityProfile when multiple legs support with same configuration but different Security Profiles is enabled
     */
    SecurityProfile determineSecurityProfileForMultipleLegsSupport(Domain domain) throws SecurityProfileException;

    /**
     * Returns true if at least one Security Profile is defined in the properties file
     *
     * @return true if at least one Security Profile is defined the properties file
     */
    Boolean areSecurityProfilesConfigured(Domain domain);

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
