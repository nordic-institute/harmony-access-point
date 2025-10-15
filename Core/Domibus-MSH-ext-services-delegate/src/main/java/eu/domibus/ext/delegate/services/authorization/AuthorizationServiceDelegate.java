package eu.domibus.ext.delegate.services.authorization;

import org.apache.commons.lang3.StringUtils;
import eu.domibus.api.pmode.PModeService;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.usermessage.domain.PartyId;
import eu.domibus.api.usermessage.domain.Service;
import eu.domibus.api.usermessage.domain.UserMessage;
import eu.domibus.core.crypto.spi.PullRequestPmodeData;
import eu.domibus.core.crypto.spi.model.AuthorizationException;
import eu.domibus.core.crypto.spi.model.UserMessagePmodeData;
import eu.domibus.ext.delegate.mapper.DomibusExtMapper;
import eu.domibus.ext.domain.PullRequestDTO;
import eu.domibus.ext.domain.SecurityProfileDTO;
import eu.domibus.ext.domain.UserMessageDTO;

import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Set;

/**
 * @author Thomas Dussart
 * @since 4.2
 */
@org.springframework.stereotype.Service
public class AuthorizationServiceDelegate implements eu.domibus.api.authorization.AuthorizationService {

    protected DomibusExtMapper domibusExtMapper;

    protected PModeService pModeService;

    protected AuthorizationSpiProviderImpl authorizationSpiProviderImpl;

    public AuthorizationServiceDelegate(DomibusExtMapper domibusExtMapper, PModeService pModeService, AuthorizationSpiProviderImpl authorizationSpiProviderImpl) {
        this.domibusExtMapper = domibusExtMapper;
        this.pModeService = pModeService;
        this.authorizationSpiProviderImpl = authorizationSpiProviderImpl;
    }

    public void authorize(
            List<X509Certificate> signingCertificateTrustChain,
            X509Certificate signingCertificate,
            UserMessage userMessage,
            SecurityProfile securityProfile) {
        Service service = userMessage.getCollaborationInfo().getService();
        String serviceName = pModeService.findServiceName(service.getValue(), service.getType());
        String actionName = pModeService.findActionName(userMessage.getCollaborationInfo().getAction());
        String partyName = null;
        Set<PartyId> partyIds = userMessage.getPartyInfo().getFrom().getPartyId();
        for (PartyId partyId : partyIds) {
            partyName = pModeService.findPartyName(partyId.getValue(), partyId.getType());
            if (StringUtils.isNotEmpty(partyName)) {
                break;
            }
        }
        UserMessageDTO userMessageDTO = domibusExtMapper.userMessageToUserMessageDTO(userMessage);
        SecurityProfileDTO securityProfileDTO = domibusExtMapper.securityProfileApiToDTO(securityProfile);
        UserMessagePmodeData userMessagePmodeData = new UserMessagePmodeData(serviceName, actionName, partyName);
        authorizationSpiProviderImpl.getAuthorizationService().authorize(signingCertificateTrustChain, signingCertificate,
                userMessageDTO, securityProfileDTO, userMessagePmodeData);
    }

    @Override
    public void authorize(List<X509Certificate> signingCertificateTrustChain,
                          X509Certificate signingCertificate,
                          String mpcValue,
                          SecurityProfile securityProfile) {
        final String mpcName;
        try {
            mpcName = pModeService.findMpcName(mpcValue); // this splits the MPC value if necessary
        } catch (Exception e) {
            throw new AuthorizationException(e);
        }
        final PullRequestPmodeData pullRequestPmodeData = new PullRequestPmodeData(mpcName);
        final PullRequestDTO pullRequestDTO = new PullRequestDTO(mpcValue);
        final SecurityProfileDTO securityProfileDTO = domibusExtMapper.securityProfileApiToDTO(securityProfile);
        authorizationSpiProviderImpl.getAuthorizationService().authorize(signingCertificateTrustChain, signingCertificate, pullRequestDTO, securityProfileDTO, pullRequestPmodeData);
    }
}
