package eu.domibus.core.property.store;

import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.NoResultException;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of the UI-owned configuration store. Writes go through the entity manager so
 * every change produces an Envers revision. The upsert and delete keep the single-row semantics
 * the ladder relies on.
 */
@Repository
public class HarmonyStoredPropertyDaoImpl extends BasicDao<HarmonyStoredPropertyEntity> implements
    HarmonyStoredPropertyDao {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(
        HarmonyStoredPropertyDaoImpl.class);

    public HarmonyStoredPropertyDaoImpl() {
        super(HarmonyStoredPropertyEntity.class);
    }

    @Override
    public Optional<HarmonyStoredPropertyEntity> find(String domainCode, String propertyName) {
        TypedQuery<HarmonyStoredPropertyEntity> query = em.createNamedQuery("HarmonyStoredProperty.findByKey", HarmonyStoredPropertyEntity.class);
        query.setParameter("DOMAIN_CODE", domainCode);
        query.setParameter("PROPERTY_NAME", propertyName);
        try {
            return Optional.of(query.getSingleResult());
        } catch (NoResultException noRow) {
            return Optional.empty();
        }
    }

    @Override
    public List<HarmonyStoredPropertyEntity> findAll() {
        return em.createNamedQuery("HarmonyStoredProperty.findAll", HarmonyStoredPropertyEntity.class).getResultList();
    }

    @Override
    @Transactional
    public void saveOrUpdate(String domainCode, String propertyName, String value) {
        String stored = value == null ? "" : value;
        Optional<HarmonyStoredPropertyEntity> existing = find(domainCode, propertyName);
        if (existing.isPresent()) {
            // the entity is managed within this transaction: dirty checking persists the change
            existing.get().setPropertyValue(stored);
            LOG.debug("Updated stored config row for domain [{}] property [{}]", domainCode, propertyName);
            return;
        }
        HarmonyStoredPropertyEntity entity = new HarmonyStoredPropertyEntity();
        entity.setDomainCode(domainCode);
        entity.setPropertyName(propertyName);
        entity.setPropertyValue(stored);
        em.persist(entity);
        LOG.debug("Inserted stored config row for domain [{}] property [{}]", domainCode, propertyName);
    }

    @Override
    @Transactional
    public void deleteByKey(String domainCode, String propertyName) {
        Optional<HarmonyStoredPropertyEntity> existing = find(domainCode, propertyName);
        if (existing.isEmpty()) {
            LOG.debug("No stored config row to delete for domain [{}] property [{}]", domainCode, propertyName);
            return;
        }
        em.remove(existing.get());
        LOG.debug("Deleted stored config row for domain [{}] property [{}]", domainCode, propertyName);
    }

    @Override
    public boolean hasEncryptedRows() {
        Long encryptedRows = em.createNamedQuery("HarmonyStoredProperty.countEncryptedRows", Long.class)
                .getSingleResult();
        return encryptedRows > 0;
    }
}
