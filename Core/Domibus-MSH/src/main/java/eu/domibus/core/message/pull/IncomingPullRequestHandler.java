package eu.domibus.core.message.pull;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.ebms3.model.Ebms3PullRequest;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.receiver.handler.IncomingMessageHandler;
import eu.domibus.core.message.MessageExchangeService;
import eu.domibus.core.metrics.Counter;
import eu.domibus.core.metrics.Timer;
import eu.domibus.core.security.AuthorizationServiceImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.xml.soap.SOAPMessage;

/**
 * Handles the incoming AS4 pull request
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
@Service
public class IncomingPullRequestHandler implements IncomingMessageHandler {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(IncomingPullRequestHandler.class);

    @Autowired
    private PullRequestHandler pullRequestHandler;

    @Autowired
    private MessageExchangeService messageExchangeService;

    @Autowired
    private AuthorizationServiceImpl authorizationService;

    @Override
    @Timer(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    @Counter(clazz = IncomingPullRequestHandler.class, value = "incoming_pull_request")
    public SOAPMessage processMessage(SOAPMessage request, Ebms3MessagingWithSecurityProfileMetadata ebms3MessagingWithSecurityProfileMetadata) throws EbMS3Exception {
        Ebms3Messaging messaging = ebms3MessagingWithSecurityProfileMetadata.getEbms3Messaging();
        Ebms3PullRequest pullRequest = messaging.getSignalMessage().getPullRequest();
        authorizationService.authorizePullRequest(request, pullRequest.getMpc());
        LOG.trace("before pull request.");

        String refToMessageId = messaging.getSignalMessage().getMessageInfo() == null ? null :
                messaging.getSignalMessage().getMessageInfo().getMessageId();
        LOG.trace("Incoming pull request with id [{}] and mpc [{}]", refToMessageId, pullRequest.getMpc());

        final SOAPMessage soapMessage = handlePullRequest(pullRequest.getMpc(), refToMessageId);
        LOG.trace("returning pull request message.");
        return soapMessage;
    }

    protected SOAPMessage handlePullRequest(String mpc, String refToMessageId) {
        LOG.debug("Extract process on MPC [{}]", mpc);
        PullContext pullContext = messageExchangeService.extractProcessOnMpc(mpc);

        LOG.debug("Retrieve ready to pull User message for mpc: [{}]", mpc);
        String messageId = messageExchangeService.retrieveReadyToPullUserMessageId(mpc, pullContext.getInitiator());

        return pullRequestHandler.handlePullRequest(messageId, pullContext, refToMessageId);
    }
}
