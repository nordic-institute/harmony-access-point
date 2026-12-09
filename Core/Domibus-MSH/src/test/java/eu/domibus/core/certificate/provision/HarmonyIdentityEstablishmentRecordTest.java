package eu.domibus.core.certificate.provision;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.sql.Timestamp;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyIdentityEstablishmentRecordTest {

    @Mock
    EntityManagerFactory entityManagerFactory;

    @Mock
    EntityManager entityManager;

    @Mock
    Query query;

    @Mock
    PlatformTransactionManager transactionManager;

    @Mock
    TransactionStatus transaction;

    private HarmonyIdentityEstablishmentRecord record() {
        when(entityManagerFactory.createEntityManager()).thenReturn(entityManager);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(transactionManager.getTransaction(any())).thenReturn(transaction);
        return new HarmonyIdentityEstablishmentRecord(entityManagerFactory, transactionManager);
    }

    @Test
    void theReadAsksForTheIdentityGroupInsideItsOwnTransactionAndAnswersPresence() {
        when(query.getResultList()).thenReturn(List.of("identity-stores"));
        HarmonyIdentityEstablishmentRecord record = record();

        assertTrue(record.isRecorded());

        InOrder order = inOrder(transactionManager, entityManager, query);
        order.verify(transactionManager).getTransaction(argThatRequiresNew());
        order.verify(entityManager).createNativeQuery("SELECT NAME FROM HARMONY_AP_PROVISIONED WHERE NAME = :name");
        order.verify(query).setParameter("name", "identity-stores");
        order.verify(query).getResultList();
        order.verify(transactionManager).commit(transaction);
    }

    @Test
    void anAbsentRowAnswersNotRecorded() {
        when(query.getResultList()).thenReturn(List.of());

        assertFalse(record().isRecorded());
    }

    @Test
    void theWriteInsertsTheGroupWithTheNodeInsideItsOwnTransaction() {
        HarmonyIdentityEstablishmentRecord record = record();

        record.record("node-1");

        InOrder order = inOrder(transactionManager, entityManager, query);
        order.verify(transactionManager).getTransaction(argThatRequiresNew());
        order.verify(entityManager).createNativeQuery(
                "INSERT INTO HARMONY_AP_PROVISIONED (NAME, CREATED_AT, CREATED_BY) VALUES (:name, :createdAt, :createdBy)");
        order.verify(query).setParameter("name", "identity-stores");
        order.verify(query).setParameter(eq("createdAt"), any(Timestamp.class));
        order.verify(query).setParameter("createdBy", "node-1");
        order.verify(query).executeUpdate();
        order.verify(transactionManager).commit(transaction);
    }

    @Test
    void aFailedStatementIsAnsweredAsTheRecordsOwnFailure() {
        HarmonyIdentityEstablishmentRecord record = record();
        IllegalArgumentException databaseFailure = new IllegalArgumentException("table missing");
        when(query.getResultList()).thenThrow(databaseFailure);

        IllegalStateException failure = assertThrows(IllegalStateException.class, record::isRecorded);

        assertEquals("Could not read the identity establishment record", failure.getMessage());
        assertEquals(databaseFailure, failure.getCause());
    }

    private static TransactionDefinition argThatRequiresNew() {
        return argThat(definition -> definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
}
