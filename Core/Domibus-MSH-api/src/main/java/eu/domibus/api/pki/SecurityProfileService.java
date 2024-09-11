package eu.domibus.api.pki;

import eu.domibus.api.model.UserMessage;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.security.CertificatePurpose;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.api.security.SecurityProfileMetadata;
import org.w3c.dom.Node;

import java.util.List;

/**
 * Provides services needed by the Security Profiles feature
 *
 * @author Lucian FURCA
 * @since 5.2
 */
public interface SecurityProfileService {
    boolean isSecurityPolicySet(String policyFromSecurityProfile, SecurityProfile securityProfile, String legName) throws PModeException;

    /**
     * Retrieves the Asymmetric Signature Algorithm corresponding to the security profile, defaulting to RSA_SHA256
     * correspondent if no security profile is defined
     *
     * @param policyFromSecurity the policy name from the Security entity
     * @param securityProfile the security profile
     * @param legName the configured leg name
     * @throws PModeException thrown when the legConfiguration contains an invalid security profile
     * @return the Asymmetric Signature Algorithm
     */
    String getSecurityAlgorithm(String policyFromSecurity, SecurityProfile securityProfile, String legName) throws PModeException;

    /**
     * Creates the certificate alias in the form: partyName_securityProfile_certificatePurpose if security profiles are configured.
     * If no security profiles are configured then the alias consists only of the partyName, this being considered as a legacy alias
     *
     * @param partyName the party name
     * @param securityProfile the configured security profile, or null if no security profile is configured
     * @param certificatePurpose can be SIGN, ENCRYPT, DECRYPT
     * @return the alias created as described above
     */
    String getCertificateAliasForPurpose(String partyName, SecurityProfile securityProfile, CertificatePurpose certificatePurpose);

    CertificatePurpose extractCertificatePurpose(String alias);

    SecurityProfile extractSecurityProfile(String alias);

    /**
     * Checks if the signing certificate of the acknowledgement message sender is in the TrustStore
     *
     * @param securityProfile - the SecurityProfile
     * @param userMessage     - the UserMessage that was sent
     */
    void checkIfAcknowledgmentSigningCertificateIsInTheTrustStore(final SecurityProfile securityProfile, UserMessage userMessage);

    /**
     * Retrieves the Security Profile based on the Signature and Encryption Algorithms from the SoapMessage
     *
     * @param signatureAlgorithm the signatureAlgorithm from the message
     * @param encryptionAlgorithm the encryptionAlgorithm from the message
     * @throws SecurityProfileException is thrown when the signature algorithm and encryption algorithm do not match with a security profile
     * @return the determined Security Profile
     */
    SecurityProfile getSecurityProfileBasedOnMessageAlgorithms(String signatureAlgorithm, String encryptionAlgorithm) throws SecurityProfileException;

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
     * from the domibus.properties file
     *
     * @return a list of ordered Security Profiles
     */
    List<SecurityProfile> getSecurityProfilesPriorityList();

    /**
     * Returns the Security Profiles defined in domibus.properties
     *
     * @return the list of configured Security Profiles
     */
    List<SecurityProfile> getDefinedSecurityProfiles();

    /**
     * Returns true if at least one Security Profile is defined in domibus.properties
     *
     * @return true if at least one Security Profile is defined
     */
    Boolean areSecurityProfilesConfigured();

    /**
     * Returns true if a keystore legacy alias is defined in domibus.properties
     *
     * @return true if a keystore legacy alias is defined in domibus.properties
     */
    Boolean isLegacySingleAliasKeystoreDefined();

    /**
     * Returns the highest ranking Security Profile defined in the domibus.security.profile.order list from domibus.properties
     *
     * @throws SecurityProfileException - if none of the Security Profile from the order list is defined in domibus.properties
     *
     * @return the highest ranking Security Profile defined in the domibus.security.profile.order
     */
    SecurityProfile getTheHighestRankingDefinedSecurityProfile(List<SecurityProfile> definedSecurityProfilesList,
                                                               List<SecurityProfile> securityProfilesOrderList) throws SecurityProfileException;

}