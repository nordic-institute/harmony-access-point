package eu.domibus.core.message;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.message.pull.PullContext;

/**
 * @author Thomas Dussart
 * @since 3.3
 * Service returning information about the message exchange.
 */

public interface MessageExchangeService {

    /**
     * @return SEND_ENQUEUED for PUSH and READY_TO_PULL for PULL.
     */
    MessageStatusEntity getMessageStatusForProcessingType(ProcessingType processingType);


    /**
     * Load pmode and find pull process in order to initialize pull request(s). Return the number of pull requests initiated.
     */
    int initiatePullRequests();

    /**
     * Load pmode and find pull process in order to initialize pull request(s) for the given mpc. Return the number of pull requests initiated.
     *
     * @param mpc the mpc of the exchange
     */
    int initiatePullRequests(final String mpc);

    /**
     * Check if a message exist for the association mpc/responder. If it does it returns the first one that arrived.
     *
     * @param mpc       the mpc contained in the pull request.
     * @param initiator the party for who this message is related.
     * @return a UserMessage id  if found.
     */
    String retrieveReadyToPullUserMessageId(String mpc, Party initiator);

    /**
     * When a pull request comes in, there is very little information.  From this information we retrieve
     * the initiator, the responder and the pull process leg configuration from wich we can retrieve security information
     *
     * @param mpcQualifiedName the mpc attribute within the pull request.
     * @return a pullcontext with all the information needed to continue with the pull process.
     */
    PullContext extractProcessOnMpc(String mpcQualifiedName);

    void verifyReceiverCertificate(SecurityProfileConfiguration securityProfileConfiguration, final LegConfiguration legConfiguration, String receiverName);

    void verifySenderCertificate(SecurityProfileConfiguration securityProfileConfiguration, LegConfiguration legConfiguration, String receiverName);

    /**
     * See {@link MpcService#forcePullOnMpc(String)}
     */
    boolean forcePullOnMpc(String mpc);

    /**
     * See {@link MpcService#forcePullOnMpc(UserMessage)}
     */
    boolean forcePullOnMpc(UserMessage userMessage);

    /**
     * See {@link MpcService#extractInitiator(String)}
     */
    String extractInitiator(String mpc);

    /**
     * See {@link MpcService#extractBaseMpc(String)}
     */
    String extractBaseMpc(String mpc);
}
