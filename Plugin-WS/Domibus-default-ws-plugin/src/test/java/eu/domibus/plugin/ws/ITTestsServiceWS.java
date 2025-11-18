package eu.domibus.plugin.ws;

import eu.domibus.common.JPAConstants;
import eu.domibus.plugin.ws.backend.WSBackendMessageLogDao;
import eu.domibus.plugin.ws.backend.WSBackendMessageLogEntity;
import eu.domibus.plugin.ws.message.WSMessageLogDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.PersistenceContext;
import java.util.List;

@Service
public class ITTestsServiceWS {

    @Autowired
    private WSMessageLogDao wsMessageLogDao;

    @Autowired
    private WSBackendMessageLogDao wsBackendMessageLogDao;

    @PersistenceContext(unitName = JPAConstants.PERSISTENCE_UNIT_NAME)
    protected jakarta.persistence.EntityManager em;

    @Transactional
    protected void deleteAllWsPluginMessages() {
        wsMessageLogDao.deleteAll(wsMessageLogDao.findAll());
    }

    @Transactional
    public void createEntityAndFlush(List<WSBackendMessageLogEntity> entities) {
        for (WSBackendMessageLogEntity entity : entities) {
            wsBackendMessageLogDao.create(entity);
        }
        em.flush();
    }
}
