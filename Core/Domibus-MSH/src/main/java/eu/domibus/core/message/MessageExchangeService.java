package eu.domibus.core.message;

import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.message.pull.PullContext;

import java.util.function.BooleanSupplier;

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
     *
     * @param shouldStop if returns true stop initiating pull requests.
     */
    int initiatePullRequests(BooleanSupplier shouldStop);

    /**
     * Load pmode and find pull process in order to initialize pull request(s) for the given mpc. Return the number of pull requests initiated.
     * If shouldStop returns true stop initiating pull requests.
     *
     * @param mpc the mpc of the exchange
     * @param shouldStop if returns true stop initiating pull requests.
     */
    int initiatePullRequests(final String mpc, BooleanSupplier shouldStop);

    /**
     * Check if a message exist for the association mpc/responder. If it does it returns the first one that arrived.
     *
     * @param mpc       the mpc contained in the pull request.
     * @param initiator the party for who this message is related.
     * @return a UserMessage id  if found.
     */
    String retrieveReadyToPullUserMessageId(String mpc, Party initiator);

    /**
     * When a pull request comes in, there is very little information. From this information,
     * and taking the pmode in consideration, we retrieve the initiator, the responder and the pull process;
     * the leg configuration will be chosen based on the incoming security information.
     *
     * @param mpcQualifiedName the mpc attribute within the pull request.
     * @param securityProfile the security profile of the incoming request.
     * @return a pullcontext with all the information needed to continue with the pull process.
     */
    PullContext extractPullContextByMpc(String mpcQualifiedName, SecurityProfile securityProfile);

    void verifyReceiverCertificate(SecurityProfileConfiguration securityProfileConfiguration, final LegConfiguration legConfiguration, String receiverName);

    void verifySenderCertificate(SecurityProfileConfiguration securityProfileConfiguration, LegConfiguration legConfiguration, String senderName);

}
