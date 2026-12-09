package eu.domibus.core.audit;

import com.google.common.collect.Sets;
import eu.domibus.core.audit.model.*;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.hamcrest.CoreMatchers;
import org.hibernate.internal.SessionFactoryImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.*;
import java.util.*;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@ExtendWith(JMockitExtension.class)
public class AuditDaoImplTest {


    @Injectable
    EntityManager entityManager;
    @Tested
    AuditDaoImpl auditDao;

    @Test
    public void whereWithNoArgument(
            @Mocked CriteriaBuilder criteriaBuilder,
            @Mocked CriteriaQuery<?> criteriaQuery,
            @Mocked Root<Audit> root,
            @Mocked Predicate predicate) {
        auditDao.where(new HashSet<>(), new HashSet<>(), new HashSet<>(), null, null, criteriaBuilder, criteriaQuery, root);
        new FullVerifications() {
        };
    }

    @Test
    public void whereWithAllParametersTarget(
            @Mocked CriteriaBuilder criteriaBuilder,
            @Mocked SessionFactoryImpl sessionFactory,
            @Mocked CriteriaQuery<?> criteriaQuery,
            @Mocked Root<Audit> root,
            @Mocked Path<Object> auditTargetField,
            @Mocked Path<Object> actionField,
            @Mocked Path<Object> userField,
            @Mocked Path<Date> changedDate,
            @Mocked Path<Date> changedDate2,
            @Mocked Predicate predicate1,
            @Mocked Predicate predicate2,
            @Mocked Predicate predicate3,
            @Mocked Predicate predicate4,
            @Mocked Predicate predicate5) {
        HashSet<String> auditTargets = Sets.newHashSet("User", "Pmode");
        HashSet<String> action = Sets.newHashSet("ADD");
        HashSet<String> user = Sets.newHashSet("Admin");
        Date from = new Date();
        Date to = new Date();
        new Expectations() {{
            root.get("id").get("auditTargetName");
            times = 1;
            result = auditTargetField;

            auditTargetField.in(auditTargets);
            result = predicate1;

            root.get("id").get("action");
            times = 1;
            result = actionField;

            actionField.in(action);
            result = predicate2;

            root.get("id").get("changed");
            times = 2;
            result = changedDate;
            result = changedDate2;

            criteriaBuilder.greaterThanOrEqualTo(changedDate, from);
            result = predicate3;

            criteriaBuilder.lessThanOrEqualTo(changedDate2, to);
            result = predicate4;

            root.get("user");
            times = 1;
            result = userField;

            userField.in(user);
            result = predicate5;
        }};

        auditDao.where(
                auditTargets,
                action,
                user,
                from,
                to,
                criteriaBuilder,
                criteriaQuery,
                root);
        new FullVerifications() {{
            Predicate[] predicateList;
            criteriaQuery.where(predicateList = withCapture());
            times = 1;
            assertEquals(5, predicateList.length);
            assertThat(Arrays.asList(predicateList), CoreMatchers.hasItems(
                    predicate1,
                    predicate2,
                    predicate3,
                    predicate4));
        }};
    }

    @Test
    public void buildAuditListCriteria(@Mocked CriteriaBuilder criteriaBuilder,
                                       @Mocked CriteriaQuery<Audit> criteriaQuery,
                                       @Mocked Root<Audit> root) {
        Set<String> auditTarget = Sets.newHashSet("User", "Pmode");
        Set<String> action = Sets.newHashSet("ADD");
        Set<String> user = Sets.newHashSet("Admin");
        Date from = new Date();
        Date to = new Date();
        new Expectations() {{
            entityManager.getCriteriaBuilder();
            result = criteriaBuilder;
            criteriaBuilder.createQuery(Audit.class);
            result = criteriaQuery;
            criteriaQuery.from(Audit.class);
            result = root;
        }};
        auditDao.buildAuditListCriteria(auditTarget, action, user, from, to);
        new Verifications() {{
            criteriaQuery.select(root);
            auditDao.where(auditTarget, action, user, from, to, criteriaBuilder, criteriaQuery, root);
        }};

    }

    @Test
    public void buildAuditCountCriteria(@Mocked CriteriaBuilder criteriaBuilder,
                                        @Mocked CriteriaQuery<Audit> criteriaQuery,
                                        @Mocked Root<Audit> root,
                                        @Mocked Expression<Audit> expression) {
        Set<String> auditTarget = Sets.newHashSet("User", "Pmode");
        Set<String> action = Sets.newHashSet("ADD");
        Set<String> user = Sets.newHashSet("Admin");
        Date from = new Date();
        Date to = new Date();
        new Expectations() {{
            entityManager.getCriteriaBuilder();
            result = criteriaBuilder;
            criteriaBuilder.createQuery(Long.class);
            result = criteriaQuery;
            criteriaQuery.from(Audit.class);
            result = root;
            criteriaBuilder.count(root);
            result = expression;
        }};
        auditDao.buildAuditCountCriteria(auditTarget, action, user, from, to);
        new Verifications() {{
            criteriaQuery.select(expression);
            times = 1;
            auditDao.where(auditTarget, action, user, from, to, criteriaBuilder, criteriaQuery, root);
            times = 1;
        }};
    }

    @Test
    public void listAudit(@Mocked CriteriaQuery<?> criteriaQuery, @Mocked TypedQuery<Audit> query) {
        new Expectations() {{
            entityManager.createQuery(withAny(criteriaQuery));
        }};
        auditDao.listAudit(Sets.newHashSet("User", "Pmode"), Sets.newHashSet("ADD"), Sets.newHashSet("Admin"), new Date(), new Date(), 0, 10);
        new Verifications() {{
            query.setFirstResult(0);
            times = 1;
            query.setMaxResults(10);
            times = 1;
            query.getResultList();
            times = 1;
        }};
    }

    @Test
    public void countAudit(@Mocked CriteriaQuery<?> criteriaQuery, @Mocked TypedQuery<Long> query) {
        new Expectations() {{
            entityManager.createQuery(withAny(criteriaQuery));
        }};
        auditDao.countAudit(Sets.newHashSet("User", "Pmode"), Sets.newHashSet("ADD"), Sets.newHashSet("Admin"), new Date(), new Date());
        new Verifications() {{
            query.getSingleResult();
            times = 1;
            query.setFirstResult(0);
            times = 0;
            query.setMaxResults(10);
            times = 0;
        }};
    }

    @Test
    public void saveMessageAudit() {
        MessageAudit messageAudit = new MessageAudit();
        auditDao.saveMessageAudit(messageAudit);
        new Verifications() {{
            entityManager.persist(messageAudit);
            times = 1;
        }};
    }

    @Test
    public void savePModeAudit() {
        PModeAudit pModeAudit = new PModeAudit();
        auditDao.savePModeAudit(pModeAudit);
        new Verifications() {{
            entityManager.persist(pModeAudit);
            times = 1;
        }};
    }

    @Test
    public void savePModeArchiveAudit(@Injectable PModeArchiveAudit pModeArchiveAudit) {
        auditDao.savePModeArchiveAudit(pModeArchiveAudit);
        new Verifications() {{
            entityManager.persist(pModeArchiveAudit);
            times = 1;
        }};
    }

    @Test
    public void saveJmsMessageAudit() {
        JmsMessageAudit messageAudit = new JmsMessageAudit();
        auditDao.saveJmsMessageAudit(messageAudit);
        new Verifications() {{
            entityManager.persist(messageAudit);
            times = 1;
        }};
    }

    @Test
    public void customSortAuditNumeric() {
        Date changed = new Date();
        String auditTargetName = "auditTargetName";
        String revisionId = "revisionId";

        AuditId auditId1 = new AuditId("9", revisionId, auditTargetName, "Deleted", changed);
        Audit el1 = new Audit();
        el1.setUser("user1");
        el1.setId(auditId1);

        AuditId auditId2 = new AuditId("10", revisionId, auditTargetName, "Created", changed);
        Audit el2 = new Audit();
        el2.setUser("user1");
        el2.setId(auditId2);

        List<Audit> list = Arrays.asList(el1, el2);
        List<Audit> result = auditDao.customSortAudit(list);
        assertEquals(result.get(0).getId(), "10");
    }

    @Test
    public void customSortAuditString() {
        Date changed = new Date();
        String auditTargetName = "auditTargetName";
        String revisionId = "revisionId";

        AuditId auditId1 = new AuditId("id9", revisionId, auditTargetName, "Deleted", changed);
        Audit el1 = new Audit();
        el1.setUser("user1");
        el1.setId(auditId1);

        AuditId auditId2 = new AuditId("id10", revisionId, auditTargetName, "Created", changed);
        Audit el2 = new Audit();
        el2.setUser("user1");
        el2.setId(auditId2);

        List<Audit> list = Arrays.asList(el1, el2);
        List<Audit> result = auditDao.customSortAudit(list);
        assertEquals(result.get(0).getId(), "id9");
    }

}
