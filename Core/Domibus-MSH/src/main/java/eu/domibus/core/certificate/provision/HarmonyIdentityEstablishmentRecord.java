package eu.domibus.core.certificate.provision;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;

/**
 * The record of a completed identity establishment, which distinguishes a lost identity from a
 * first start. A row says this database has already served a completed establishment of the
 * identity stores, generated here or adopted as supplied, so material missing beside it was lost
 * rather than never created, and the only safe answer is to refuse and let the operator decide
 * between restoring and deliberately starting over. Without the record both states look alike
 * and a wiped volume would silently earn a fresh identity that no peer trusts.
 *
 * <p>Each question runs in a transaction of its own, opened fresh, so the read sees what a peer
 * committed before this node took its turn and the write commits before the caller moves on. The
 * entity manager is the factory's transaction-bound shared one, which the current domain routes
 * to that domain's schema, where the row lives.
 */
@Repository
public class HarmonyIdentityEstablishmentRecord {

    static final String IDENTITY_GROUP = "identity-stores";

    static final String REMOVE_GROUP = "DELETE FROM HARMONY_AP_PROVISIONED WHERE NAME = '" + IDENTITY_GROUP + "'";

    private static final String FIND_GROUP = "SELECT NAME FROM HARMONY_AP_PROVISIONED WHERE NAME = :name";

    private static final String RECORD_GROUP =
            "INSERT INTO HARMONY_AP_PROVISIONED (NAME, CREATED_AT, CREATED_BY) VALUES (:name, :createdAt, :createdBy)";

    private final EntityManager entityManager;

    private final TransactionTemplate unit;

    public HarmonyIdentityEstablishmentRecord(EntityManagerFactory entityManagerFactory,
                                              PlatformTransactionManager transactionManager) {
        this.entityManager = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
        this.unit = new TransactionTemplate(transactionManager);
        this.unit.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Whether a completed identity establishment is on record for the current domain's schema. */
    public boolean isRecorded() {
        try {
            return Boolean.TRUE.equals(unit.execute(status -> !entityManager.createNativeQuery(FIND_GROUP)
                    .setParameter("name", IDENTITY_GROUP)
                    .getResultList()
                    .isEmpty()));
        } catch (RuntimeException readFailure) {
            throw new IllegalStateException("Could not read the identity establishment record", readFailure);
        }
    }

    /**
     * Records the completed establishment, written after every artifact of the identity is in
     * place and validated, so an interrupted establishment leaves no record to refuse the retry.
     * The node and the moment are kept for forensics: they answer who established and when.
     */
    public void record(String nodeId) {
        try {
            unit.executeWithoutResult(status -> entityManager.createNativeQuery(RECORD_GROUP)
                    .setParameter("name", IDENTITY_GROUP)
                    .setParameter("createdAt", Timestamp.from(Instant.now()))
                    .setParameter("createdBy", nodeId)
                    .executeUpdate());
        } catch (RuntimeException writeFailure) {
            throw new IllegalStateException("Could not record the completed identity establishment", writeFailure);
        }
    }
}
