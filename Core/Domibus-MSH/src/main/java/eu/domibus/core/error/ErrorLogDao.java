package eu.domibus.core.error;

import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MSHRoleEntity;
import eu.domibus.api.model.UserMessage;
import eu.domibus.core.dao.ListDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusGeneralConstants.JPA_ESCAPE_CHAR;


/**
 * @author Christian Koch, Stefan Mueller
 */
@Repository
@Transactional
public class ErrorLogDao extends ListDao<ErrorLogEntry> {
    private static final String STR_MESSAGE_ID = "MESSAGE_ID";
    private static final String STR_MESSAGE_ENTITY_ID = "MESSAGE_ENTITY_ID";

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ErrorLogDao.class);
    public static final String MSH_ROLE = "MSH_ROLE";

    public ErrorLogDao() {
        super(ErrorLogEntry.class);
    }

    public List<ErrorLogEntry> getErrorsForMessage(String messageId, MSHRole mshRole) {
        final TypedQuery<ErrorLogEntry> query = this.em.createNamedQuery("ErrorLogEntry.findErrorsByMessageIdAndRole", ErrorLogEntry.class);
        query.setParameter(STR_MESSAGE_ID, messageId);
        query.setParameter(MSH_ROLE, mshRole);

        return initializeChildren(query.getResultList());
    }

    public List<ErrorLogEntry> getErrorsForMessage(String messageId) {
        final TypedQuery<ErrorLogEntry> query = this.em.createNamedQuery("ErrorLogEntry.findErrorsByMessageId", ErrorLogEntry.class);
        query.setParameter(STR_MESSAGE_ID, messageId);

        return initializeChildren(query.getResultList());
    }

    public List<ErrorLogEntry> getErrorsForMessage(Long messageEntityId) {
        final TypedQuery<ErrorLogEntry> query = this.em.createNamedQuery("ErrorLogEntry.findErrorsByMessageEntityId", ErrorLogEntry.class);
        query.setParameter(STR_MESSAGE_ENTITY_ID, messageEntityId);

        return initializeChildren(query.getResultList());
    }

    @Override
    protected List<Predicate> getPredicates(Map<String, Object> filters, CriteriaBuilder cb, Root<ErrorLogEntry> ele) {
        List<Predicate> predicates = new ArrayList<>();
        for (final Map.Entry<String, Object> filter : filters.entrySet()) {
            if (filter.getValue() != null) {
                if (filter.getKey().equals("mshRole")) {
                    final Join<ErrorLogEntry, MSHRoleEntity> mshRoleJoin = ele.join(ErrorLogEntry_.mshRole);
                    mshRoleJoin.on(cb.equal(mshRoleJoin.get("role"), filter.getValue()));
                } else if (filter.getValue() instanceof String) {
                    if (!filter.getValue().toString().isEmpty()) {
                        switch (filter.getKey()) {
                            case "":
                                break;
                            default:
                                predicates.add(cb.like(ele.get(filter.getKey()), (String) filter.getValue(), JPA_ESCAPE_CHAR));
                                break;
                        }
                    }
                } else if (filter.getValue() instanceof Date) {
                    if (!filter.getValue().toString().isEmpty()) {
                        switch (filter.getKey()) {
                            case "":
                                break;
                            case "timestampFrom":
                                predicates.add(cb.greaterThanOrEqualTo(ele.<Date>get("timestamp"), (Timestamp) filter.getValue()));
                                break;
                            case "timestampTo":
                                predicates.add(cb.lessThanOrEqualTo(ele.<Date>get("timestamp"), (Timestamp) filter.getValue()));
                                break;
                            case "notifiedFrom":
                                predicates.add(cb.greaterThanOrEqualTo(ele.<Date>get("notified"), (Timestamp) filter.getValue()));
                                break;
                            case "notifiedTo":
                                predicates.add(cb.lessThanOrEqualTo(ele.<Date>get("notified"), (Timestamp) filter.getValue()));
                                break;
                            default:
                                predicates.add(cb.like(ele.get(filter.getKey()), (String) filter.getValue(), JPA_ESCAPE_CHAR));
                                break;
                        }
                    }
                } else {
                    predicates.add(cb.equal(ele.<String>get(filter.getKey()), filter.getValue()));
                }
            }
        }
        return predicates;
    }

    public int deleteErrorLogsByMessageIdInError(List<Long> messageEntityIds) {
        final Query deleteQuery = em.createNamedQuery("ErrorLogEntry.deleteByMessageEntityIdsInError");
        deleteQuery.setParameter("MESSAGE_ENTITY_IDS", messageEntityIds);
        int result = deleteQuery.executeUpdate();
        LOG.trace("deleteErrorLogsByMessageIdInError result [{}]", result);
        return result;
    }

    public int deleteErrorLogsWithoutUserMessageOlderThan(int days, int batchSize) {
        int result = 0;
        LOG.debug("Going to delete ErrorLogs without messageIds older than [{}] in a batch size of [{}]", days, batchSize);
        Date deletionTime = DateUtils.addDays(new Date(), -days);

        //search the entries
        final Query selectQuery = em.createNamedQuery("ErrorLogEntry.findErrorsWithoutUserMessage");
        selectQuery.setFirstResult(0);
        if (batchSize > 0) {
            selectQuery.setMaxResults(batchSize);
        }
        selectQuery.setParameter("DELETION_DATE", deletionTime);
        selectQuery.setParameter("DEFAULT_USER_MESSAGE_ENTITY_ID", UserMessage.DEFAULT_USER_MESSAGE_ID_PK);
        List<Long> errorLogEntriesEntityIds = selectQuery.getResultList();
        LOG.debug("[{}] ErrorLogs found", errorLogEntriesEntityIds.size());

        //deletion
        if (CollectionUtils.isNotEmpty(errorLogEntriesEntityIds)) {
            final Query deleteQuery = em.createNamedQuery("ErrorLogEntry.deleteErrorsWithoutMessageIds");
            deleteQuery.setParameter("ENTITY_IDS", errorLogEntriesEntityIds);
            result = deleteQuery.executeUpdate();
            LOG.debug("Cleaned [{}] ErrorLogs without messageIds", result);
        }
        return result;
    }

    @Override
    public List<ErrorLogEntry> findPaged(final int from, final int max, final String sortColumn, final boolean asc, final Map<String, Object> filters) {
        return initializeChildren(super.findPaged(from, max, sortColumn, asc, filters));
    }

    private List<ErrorLogEntry> initializeChildren(List<ErrorLogEntry> errorLogEntries) {
        for (ErrorLogEntry errorLogEntry : errorLogEntries) {
            initializeChildren(errorLogEntry);
        }
        return errorLogEntries;
    }

    private void initializeChildren(ErrorLogEntry errorLogEntry) {
        //initialize values from the second level cache
        errorLogEntry.getMshRole();
    }


}
