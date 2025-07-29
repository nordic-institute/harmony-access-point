package eu.domibus.core.message.pull;

import com.google.common.base.Predicate;
import com.google.common.collect.Collections2;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.common.model.configuration.Process;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.Validate;

import java.util.Collection;

/**
 * @author Thomas Dussart
 * @since 3.3
 * <p>
 * Contextual class for a pull.
 */
public class PullContext {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PullContext.class);

    private Party responder;
    private Party initiator;
    private String mpcQualifiedName;
    public static final String MPC = "mpc";
    public static final String PULL_REQUEST_ID = "pullRequestId";
    public static final String PMODE_KEY = "pmodKey";
    public static final String NOTIFY_BUSINNES_ON_ERROR = "NOTIFY_BUSINNES_ON_ERROR";

    public PullContext(final Party responder, final Party initiator, final String mpcQualifiedName) {
        Validate.notNull(responder);
        Validate.notNull(initiator);
        Validate.notNull(mpcQualifiedName);
        this.mpcQualifiedName = mpcQualifiedName;
        this.responder = responder;
        this.initiator = initiator;
    }

    public Party getInitiator() {
        return initiator;
    }

    public String getMpcQualifiedName() {
        return mpcQualifiedName;
    }

    public Party getResponder() {
        return responder;
    }


}
