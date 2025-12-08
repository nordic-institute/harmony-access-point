package eu.domibus.core.pmode.provider;

import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.PModeMismatchException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

import static org.apache.commons.lang3.StringUtils.equalsIgnoreCase;

@Service
public class RetentionPModeHelper {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(RetentionPModeHelper.class);
    private static final int MAX_RETENTION = -1;

    protected final PModeProvider pModeProvider;

    public RetentionPModeHelper(PModeProvider pModeProvider) {
        this.pModeProvider = pModeProvider;
    }

    public List<String> getMpcURIList() {
        return pModeProvider.getMpcURIList();
    }

    public int getRetentionDownloadedByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            return mpc.get().getRetentionDownloaded();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of 0 for downloaded messages.", mpcURI);

        return 0;
    }

    public int getRetentionUndownloadedByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            return mpc.get().getRetentionUndownloaded();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for undownloaded messages.", mpcURI);

        return -1;
    }

    public int getRetentionSentByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            return mpc.get().getRetentionSent();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for sent messages.", mpcURI);

        return -1;
    }

    public int getRetentionSentSuccessByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);

        if (mpc.isPresent()) {
            int retentionSent = mpc.get().getRetentionSent();
            int retentionSentFailure = mpc.get().getRetentionSentFailure();
            int retentionSentSuccess = mpc.get().getRetentionSentSuccess();
            if (isDeprecatedConfigEnabled(retentionSentFailure, retentionSentSuccess)) {
                return retentionSent;
            }
            return mpc.get().getRetentionSentSuccess();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for acknowledged messages.", mpcURI);

        return MAX_RETENTION;
    }

    public int getRetentionSentFailureByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        int maxRetention = -1;

        if (mpc.isPresent()) {
            Mpc mpc1 = mpc.get();
            int retentionSent = mpc1.getRetentionSent();
            int retentionSentFailure = mpc1.getRetentionSentFailure();
            int retentionSentSuccess = mpc1.getRetentionSentSuccess();
            if (isDeprecatedConfigEnabled(retentionSentFailure, retentionSentSuccess)) {
                return retentionSent;
            }
            return mpc1.getRetentionSentFailure();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for sent failure messages.", mpcURI);

        return maxRetention;
    }

    public static boolean isDeprecatedConfigEnabled(int retentionSentFailure, int retentionSentSuccess) {
        if (retentionSentFailure > -1 || retentionSentSuccess > -1) {
            LOG.trace("One of 'retention_sent_failure' or 'retention_sent_success' are configured in the pMode. The 'retention_sent' value will be ignored.");
            return false;
        }
        LOG.debug("Deprecated Pmode configuration: 'retention_sent' is used for both success and failure cases. Replaced by the use of 'retention_sent_success' and 'retention_sent_failure'.");
        return true;
    }

    public int getMetadataRetentionOffsetByMpcURI(String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            return mpc.get().getMetadataRetentionOffset();
        }

        LOG.error("No MPC with name: [{}] found. Assuming message metadata retention offset of -1 for downloaded messages.", mpcURI);

        return -1;
    }

    public boolean isDeleteMessageMetadataByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            Mpc mpc1 = mpc.get();
            LOG.debug("Found MPC with name [{}] and isDeleteMessageMetadata [{}]", mpc1.getName(), mpc1.isDeleteMessageMetadata());
            return mpc1.isDeleteMessageMetadata();
        }

        LOG.error("No MPC with name: [{}] found. Assuming delete message metadata is false.", mpcURI);
        return false;
    }

    public int getRetentionMaxBatchByMpcURI(final String mpcURI, final int maxValue) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        if (mpc.isPresent()) {
            Mpc mpc1 = mpc.get();
            int maxBatch = mpc1.getMaxBatchDelete();
            LOG.debug("Found MPC with name [{}] and maxBatchDelete [{}]", mpc1.getName(), maxBatch);
            if (maxBatch <= 0 || maxBatch > maxValue) {
                LOG.debug("Using default maxBatch value [{}]", maxValue);
                return maxValue;
            }
            return maxBatch;
        }

        LOG.error("No MPC with name: [{}] found. Using default value for message retention batch of [{}].", mpcURI, maxValue);
        return maxValue;
    }


    protected Optional<Mpc> findMpcByQualifiedName(String mpcURI) {
        List<String> mpcURIs = getMpcURIList();
        if (!mpcURIs.stream().anyMatch(mpc -> equalsIgnoreCase(mpc, mpcURI))) {
            return Optional.empty();
        }
        try {
            return Optional.of(pModeProvider.findMpc(mpcURI));
        } catch (PModeMismatchException e) {
            // this exception is not thrown (unless some race condition): we already checked that the mpcURI exists in the pmode
            return Optional.empty();
        }
    }
}
