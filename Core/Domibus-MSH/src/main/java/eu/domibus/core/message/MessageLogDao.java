package eu.domibus.core.message;

// TODO IB check again
import eu.domibus.api.model.DomibusBaseEntity;
import eu.domibus.core.dao.ListDao;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusGeneralConstants.JPA_ESCAPE_CHAR;

/**
 * @param <F> MessageLog type: either UserMessageLog or SignalMessageLog
 * @author Federico Martini
 * @since 3.2
 */
public abstract class MessageLogDao<F extends DomibusBaseEntity> extends ListDao<F> implements MessageLogDaoBase {

    public MessageLogDao(final Class<F> type) {
        super(type);
    }

    @Override
    protected List<Predicate> getPredicates(Map<String, Object> filters, CriteriaBuilder cb, Root<F> mle) {
        List<Predicate> predicates = new ArrayList<>();
        for (Map.Entry<String, Object> filter : filters.entrySet()) {
            if (filter.getValue() != null) {
                if (filter.getValue() instanceof String) {
                    if (!filter.getValue().toString().isEmpty()) {
                        switch (filter.getKey()) {
                            case "":
                                break;
                            default:
                                predicates.add(cb.like(mle.get(filter.getKey()), (String) filter.getValue(), JPA_ESCAPE_CHAR));
                                break;
                        }
                    }
                } else if (filter.getValue() instanceof Date) {
                    if (!filter.getValue().toString().isEmpty()) {
                        switch (filter.getKey()) {
                            case "receivedFrom":
                                predicates.add(cb.greaterThanOrEqualTo(mle.<Date>get("received"), Timestamp.valueOf(filter.getValue().toString())));
                                break;
                            case "receivedTo":
                                predicates.add(cb.lessThanOrEqualTo(mle.<Date>get("received"), Timestamp.valueOf(filter.getValue().toString())));
                                break;
                            default:
                                break;
                        }
                    }
                } else {
                    predicates.add(cb.equal(mle.<String>get(filter.getKey()), filter.getValue()));
                }
            }
        }
        return predicates;
    }

    protected abstract MessageLogInfoFilter getMessageLogInfoFilter();

    @Override
    public long countEntries(Map<String, Object> filters) {
        MessageLogInfoFilter filterService = getMessageLogInfoFilter();
        String queryString = filterService.getCountMessageLogQuery(filters);
        TypedQuery<Number> query = em.createQuery(queryString, Number.class);
        query = filterService.applyParameters(query, filters);
        final Number count = query.getSingleResult();
        return count.intValue();
    }

    @Override
    public boolean hasMoreEntriesThan(Map<String, Object> filters, int limit) {
        MessageLogInfoFilter filterService = getMessageLogInfoFilter();
        String queryString = filterService.getMessageLogIdQuery(filters);
        TypedQuery<Number> query = em.createQuery(queryString, Number.class);
        query = filterService.applyParameters(query, filters);
        query.setMaxResults(1);
        query.setFirstResult(limit + 1);
        final List<Number> results = query.getResultList();
        return results.size() > 0;
    }

    public List<MessageLogInfo> findAllInfoPaged(int from, int max, String column, boolean asc, Map<String, Object> filters, List<String> fields) {
        MessageLogInfoFilter filterService = getMessageLogInfoFilter();
        String filteredMessageLogQuery = filterService.getFilterMessageLogQuery(column, asc, filters, fields);
        TypedQuery<MessageLogInfo> typedQuery = em.createQuery(filteredMessageLogQuery, MessageLogInfo.class);
        TypedQuery<MessageLogInfo> queryParameterized = filterService.applyParameters(typedQuery, filters);
        queryParameterized.setFirstResult(from);
        queryParameterized.setMaxResults(max);
        List<MessageLogInfo> result = queryParameterized.getResultList();
        return result;
    }

    public List<Long> findMessageEntityIdsPaged(Map<String, Object> filters, int max) {
        MessageLogInfoFilter filterService = getMessageLogInfoFilter();
        String queryString = filterService.getMessageLogIdQuery(filters);
        TypedQuery<Long> query = em.createQuery(queryString, Long.class);
        query = filterService.applyParameters(query, filters);
        query.setMaxResults(max);
        List<Long> ids = query.getResultList();
        return ids;
    }
}
