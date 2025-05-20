package eu.domibus.core.pmode.provider;

import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;
import java.util.List;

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
            int retentionSentSuccess = mpc.get().getRetentionSentSuccess();

            return getRetentionValue(retentionSent, MAX_RETENTION, retentionSentSuccess);

        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for acknowledged messages.", mpcURI);

        return MAX_RETENTION;
    }

    /**
     * Get the correct retention value by checking the 'retention_sent', 'retention_sent_success' or 'retention_sent_failure' values configuration in the PMode.
     * If no value is configured for any retention attribute, the default value will be -1.
     * Exclude the 'retention_sent' value, if the 'retention_sent_success' or 'retention_sent_failure' is configuration in the PMode. The deletion of expired ACKNOWLEDGED or SENT_FAILURE messages will be performed based on those values of 'retention_sent_success' or 'retention_sent_failure'.
     * ex: If retention_sent= 5 and retention_sent_success = 4 are configuration in the PMode, the retention value will be 4.
     * ex: If retention_sent= 5 and retention_sent_failure = 4 are configuration in the PMode, the retention value will be 4.
     * ex: If retention_sent= 5 and 'retention_sent_success' , retention_sent_failure  are not configuration in the PMode, the retention value will be 5.
     * ex: If 'retention_sent', 'retention_sent_success', 'retention_sent_failure'  are not configuration in the PMode, the default retention value will be -1.
     *
     * @return Integer retention value
     */
    private static Integer getRetentionValue(int retentionSent, int maxRetention, int retentionSentSuccessOrFailure) {
        if (retentionSent > maxRetention && retentionSentSuccessOrFailure > maxRetention) {
            LOG.warn("Ignoring the 'retention_sent' value. The 'retention_sent_success' or 'retention_sent_failure' value is present in the pMode, so the retention of 'ACKNOWLEDGED' or 'SEND_FAILURE' messages will be performed based on this value.");
            return retentionSentSuccessOrFailure;
        } else if (retentionSent > maxRetention && retentionSentSuccessOrFailure == maxRetention) {
            return retentionSent;
        }
        return maxRetention;
    }

    public int getRetentionSentFailureByMpcURI(final String mpcURI) {
        Optional<Mpc> mpc = findMpcByQualifiedName(mpcURI);
        int maxRetention = -1;

        if (mpc.isPresent()) {
            int retentionSent = mpc.get().getRetentionSent();
            int retentionSentFailure = mpc.get().getRetentionSentFailure();
            return getRetentionValue(retentionSent, maxRetention, retentionSentFailure);
        }

        LOG.error("No MPC with name: [{}] found. Assuming message retention of -1 for sent failure messages.", mpcURI);

        return maxRetention;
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
        } catch (EbMS3Exception e) { // this exception is not thrown (unless some race condition): we already checked that the mpcURI exists in the pmode
            return Optional.empty();
        }
    }
}
