package eu.domibus.core.earchive;

import eu.domibus.api.earchive.*;
import eu.domibus.api.model.MessageStatus;
import eu.domibus.api.model.MessageStatusEntity;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.core.message.MessageStatusDao;
import eu.domibus.core.util.QueryUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.*;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static java.util.Collections.singletonList;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

/**
 * @author François Gautier
 * @since 5.0
 */
@Repository
public class EArchiveBatchDao extends BasicDao<EArchiveBatchEntity> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EArchiveBatchDao.class);

    private final QueryUtil queryUtil;

    private final MessageStatusDao messageStatusDao;

    public EArchiveBatchDao(QueryUtil queryUtil, MessageStatusDao messageStatusDao) {
        super(EArchiveBatchEntity.class);
        this.queryUtil = queryUtil;
        this.messageStatusDao = messageStatusDao;
    }

    public EArchiveBatchEntity findEArchiveBatchByBatchEntityId(long entityId) {
        TypedQuery<EArchiveBatchEntity> query = this.em.createNamedQuery("EArchiveBatchEntity.findByEntityId", EArchiveBatchEntity.class);
        query.setParameter("BATCH_ENTITY_ID", entityId);
        return getFirstResult(query);
    }

    @Transactional
    public EArchiveBatchEntity findEArchiveBatchByBatchId(String batchId) {
        TypedQuery<EArchiveBatchEntity> query = this.em.createNamedQuery("EArchiveBatchEntity.findByBatchId", EArchiveBatchEntity.class);
        query.setParameter("BATCH_ID", batchId);
        return getFirstResult(query);
    }

    protected <T> T getFirstResult(TypedQuery<T> query) {
        List<T> resultList = query.getResultList();
        if (isEmpty(resultList)) {
            return null;
        }
        return resultList.get(0);
    }

    @Transactional
    public void markAsDeleted(EArchiveBatchEntity eArchiveBatch) {
        if (eArchiveBatch.getDateDeleted() == null) {
            LOG.info("Marking as deleted eArchive batch [{}]", eArchiveBatch.getBatchId());
            eArchiveBatch.setDateDeleted(new Date());
            merge(eArchiveBatch);
        }
        else {
            LOG.warn("The eArchive batch with id [{}] was already marked as deleted on [{}]", eArchiveBatch.getBatchId(), eArchiveBatch.getDateDeleted());
        }
    }

    @Transactional
    public EArchiveBatchEntity setStatus(EArchiveBatchEntity eArchiveBatch, EArchiveBatchStatus status, String message, String code) {
        eArchiveBatch.setEArchiveBatchStatus(status);
        eArchiveBatch.setMessage(message);
        eArchiveBatch.setDomibusCode(code);
        return merge(eArchiveBatch);
    }

    @Transactional
    public void expireBatches(final Date limitDate) {
        final Query query = em.createNamedQuery("EArchiveBatchEntity.updateStatusByDate");
        query.setParameter("LIMIT_DATE", limitDate);
        query.setParameter("STATUSES", singletonList(EArchiveBatchStatus.EXPORTED));
        query.setParameter("NEW_STATUS", EArchiveBatchStatus.EXPIRED);
        query.executeUpdate();
    }

    @Transactional
    public List<EArchiveBatchEntity> findByStatusExcludingDeleted(List<EArchiveBatchStatus> statuses, Integer pageSize) {
        TypedQuery<EArchiveBatchEntity> query = em.createNamedQuery("EArchiveBatchEntity.findByStatusExcludingDeleted", EArchiveBatchEntity.class);
        LOG.debug("Searching eArchive batches that have one of the statuses [{}]", statuses);
        query.setParameter("STATUSES", statuses);
        queryUtil.setPaginationParametersToQuery(query, 0, pageSize);
        return query.getResultList();
    }

    @Transactional
    public List<EArchiveBatchEntity> findByStatusIncludingDeleted(List<EArchiveBatchStatus> statuses, Integer pageSize) {
        TypedQuery<EArchiveBatchEntity> query = em.createNamedQuery("EArchiveBatchEntity.findByStatusIncludingDeleted", EArchiveBatchEntity.class);;
        LOG.debug("Searching eArchive batches that were deleted or that have one of the statuses [{}]", statuses);
        query.setParameter("STATUSES", statuses);
        queryUtil.setPaginationParametersToQuery(query, 0, pageSize);
        return query.getResultList();
    }

    public List<EArchiveBatchEntity> getBatchRequestList(EArchiveBatchFilter filter) {

        CriteriaBuilder builder = em.getCriteriaBuilder();

        CriteriaQuery<EArchiveBatchEntity> criteria = builder.createQuery(EArchiveBatchEntity.class);
        final Root<EArchiveBatchEntity> eArchiveBatchRoot = criteria.from(EArchiveBatchEntity.class);
        // Most recent request first. The request date holds whole seconds on the engines Harmony
        // deploys on and is not always set, so batches tie on it routinely and each engine would
        // break the tie its own way. The identifier completes the order without claiming a recency
        // the business data does not carry.
        criteria.orderBy(
                builder.desc(eArchiveBatchRoot.get(EArchiveBatchEntity_.dateRequested)),
                builder.asc(eArchiveBatchRoot.get(EArchiveBatchEntity_.entityId)));
        List<Predicate> predicates = getPredicates(filter, builder, eArchiveBatchRoot);
        criteria.where(predicates.toArray(new Predicate[0]));
        TypedQuery<EArchiveBatchEntity> batchQuery = em.createQuery(criteria);

        queryUtil.setPaginationParametersToQuery(batchQuery, filter.getPageStart(), filter.getPageSize());

        return batchQuery.getResultList();
    }

    public Long getBatchRequestListCount(EArchiveBatchFilter filter) {
        CriteriaBuilder builder = em.getCriteriaBuilder();

        CriteriaQuery<Long> criteria = builder.createQuery(Long.class);
        Root<EArchiveBatchEntity> eArchiveBatchRoot = criteria.from(EArchiveBatchEntity.class);
        criteria.select(builder.count(eArchiveBatchRoot));
        List<Predicate> predicates = getPredicates(filter, builder, eArchiveBatchRoot);
        criteria.where(predicates.toArray(new Predicate[0]));
        return em.createQuery(criteria).getSingleResult();
    }

    public List<EArchiveBatchUserMessage> getNotArchivedMessages(Long startMessageId, Long endMessageId, Integer pageStart, Integer pageSize) {
        TypedQuery<EArchiveBatchUserMessage> query = this.em.createNamedQuery("UserMessageLog.findMessagesNotArchivedAsc", EArchiveBatchUserMessage.class);
        query.setParameter("LAST_ENTITY_ID", startMessageId);
        query.setParameter("MAX_ENTITY_ID", endMessageId);
        query.setParameter("STATUSES", messageStatusDao.getEntitiesOf(MessageStatus.getSuccessfulStates()));
        queryUtil.setPaginationParametersToQuery(query, pageStart, pageSize);
        return query.getResultList();
    }

    public Long getNotArchivedMessageCountForPeriod(Long startMessageId, Long endMessageId) {
        TypedQuery<Long> query = em.createNamedQuery("UserMessageLog.countMessagesNotArchived", Long.class);
        query.setParameter("LAST_ENTITY_ID", startMessageId);
        query.setParameter("MAX_ENTITY_ID", endMessageId);

        List<MessageStatusEntity> statuses = messageStatusDao.getEntitiesOf(MessageStatus.getSuccessfulStates());
        query.setParameter("STATUSES", statuses);

        return query.getSingleResult();
    }

    private List<Predicate> getPredicates(EArchiveBatchFilter filter, CriteriaBuilder builder, Root<EArchiveBatchEntity> eArchiveBatchRoot) {
        List<Predicate> predicates = new ArrayList<>();
        // filter by batch request date
        if (filter.getStartDate() != null) {
            predicates.add(builder.greaterThanOrEqualTo(eArchiveBatchRoot.get(EArchiveBatchEntity_.dateRequested), filter.getStartDate()));
        }
        if (filter.getEndDate() != null) {
            predicates.add(builder.lessThan(eArchiveBatchRoot.get(EArchiveBatchEntity_.dateRequested), filter.getEndDate()));
        }
        // the "batch MessageId" is a range. Check if start and end message Id falls into the range
        if (filter.getMessageStarId() != null) {
            predicates.add(builder.greaterThanOrEqualTo(eArchiveBatchRoot.get(EArchiveBatchEntity_.firstPkUserMessage), filter.getMessageStarId()));
        }
        if (filter.getMessageEndId() != null) {
            predicates.add(builder.lessThan(eArchiveBatchRoot.get(EArchiveBatchEntity_.lastPkUserMessage), filter.getMessageEndId()));
        }

        // filter by type
        if (filter.getRequestTypes() != null && !filter.getRequestTypes().isEmpty()) {
            Expression<EArchiveRequestType> statusExpression = eArchiveBatchRoot.get(EArchiveBatchEntity_.requestType);
            predicates.add(statusExpression.in(filter.getRequestTypes()));
        }

        // filter by batch status list.
        List<EArchiveBatchStatus> statusList = filter.getStatusList();
        Path<Date> dateDeletedExpression = eArchiveBatchRoot.get(EArchiveBatchEntity_.dateDeleted);
        if (statusList != null && !statusList.isEmpty()) {
            Expression<EArchiveBatchStatus> statusExpression = eArchiveBatchRoot.get(EArchiveBatchEntity_.eArchiveBatchStatus);
            if (filter.getIncludeDeletedBatches() != null && filter.getIncludeDeletedBatches()) {
                predicates.add(builder.or(statusExpression.in(statusList), dateDeletedExpression.isNotNull()));
            }
            if (filter.getIncludeDeletedBatches() != null && !filter.getIncludeDeletedBatches()) {
                predicates.add(statusExpression.in(statusList));
                predicates.add(dateDeletedExpression.isNull());
            }
            if (filter.getIncludeDeletedBatches() == null) {
                predicates.add(statusExpression.in(statusList));
            }

        } else if (filter.getIncludeDeletedBatches() != null && filter.getIncludeDeletedBatches()) {
            predicates.add(dateDeletedExpression.isNotNull());
        } else if (filter.getIncludeDeletedBatches() != null && !filter.getIncludeDeletedBatches()) {
            predicates.add(dateDeletedExpression.isNull());
        }

        // by default (null) or if values is false return all batches which do not have exported set to true
        // for returnReExportedBatches return all batches - do not set condition
        if (filter.getIncludeReExportedBatches() == null || !filter.getIncludeReExportedBatches()) {
            // Note: reExported column is false by default and it should not be null
            Expression<Boolean> expression = eArchiveBatchRoot.get(EArchiveBatchEntity_.reExported);
            predicates.add(builder.equal(expression, Boolean.FALSE));
        }
        return predicates;
    }
}
