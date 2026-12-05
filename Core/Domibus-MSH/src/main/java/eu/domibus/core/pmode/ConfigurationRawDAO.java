package eu.domibus.core.pmode;

import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.common.model.configuration.ConfigurationRaw;
import eu.domibus.core.audit.envers.RevisionLog;
import eu.domibus.core.dao.BasicDao;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.query.AuditEntity;
import org.hibernate.envers.query.AuditQuery;
import org.springframework.stereotype.Repository;

import jakarta.persistence.NoResultException;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.stream.Collectors;

@Repository
public class ConfigurationRawDAO extends BasicDao<ConfigurationRaw> {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ConfigurationRawDAO.class);

    public ConfigurationRawDAO() {
        super(ConfigurationRaw.class);
    }

    public ConfigurationRaw getConfigurationRaw(long id) {
        final TypedQuery<ConfigurationRaw> query = this.em.createNamedQuery("ConfigurationRaw.getById", ConfigurationRaw.class);
        query.setParameter("CONF_ID", id);
        try {
            return query.getSingleResult();
        } catch (NoResultException ex) {
            LOG.trace("No PMode for id=[{}]", id, ex);
            return null;
        }
    }

    public List<PModeArchiveInfo> getDetailedConfigurationRaw() {
        AuditReader auditReader = AuditReaderFactory.get(em);
        //load Configuration raw + audit, skipping the deleted rows.
        AuditQuery auditQuery = auditReader.createQuery().forRevisionsOfEntity(ConfigurationRaw.class, false, false);
        //retrieve only the last revision or each entity.
        auditQuery.add(AuditEntity.revisionNumber().maximize().computeAggregationInInstanceContext());
        //sort by configuration date, then by identifier. The order has to be total because the
        //console reads the first entry as the current configuration, and two uploads can persist
        //the same date. Descending is what makes that entry the one getCurrentRawConfiguration
        //returns.
        auditQuery.addOrder(AuditEntity.property("configurationDate").desc());
        auditQuery.addOrder(AuditEntity.id().desc());

        List<Object[]> resultList = auditQuery.getResultList();
        return resultList.stream().map(o -> {
            ConfigurationRaw configurationRaw = (ConfigurationRaw) o[0];
            RevisionLog revisionLog = (RevisionLog) o[1];
            return new PModeArchiveInfo(
                    configurationRaw.getEntityId(),
                    configurationRaw.getConfigurationDate(),
                    revisionLog.getUserName(),
                    configurationRaw.getDescription());
        }).collect(Collectors.toList());
    }

    public void deleteById(long id) {
        final ConfigurationRaw configurationRaw = read(id);
        this.delete(configurationRaw);
    }

    public ConfigurationRaw getCurrentRawConfiguration() {
        final TypedQuery<ConfigurationRaw> query = this.em.createNamedQuery("ConfigurationRaw.getCurrent", ConfigurationRaw.class);
        query.setMaxResults(1);
        List<ConfigurationRaw> list = query.getResultList();
        if(list.isEmpty()) {
            LOG.info("No current PMode configuration found");
            return null;
        }
        return list.get(0);
    }
}
