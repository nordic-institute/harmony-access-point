package eu.domibus.core;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.spring.lock.LockDao;
import eu.domibus.core.spring.lock.LockEntity;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.NoResultException;

import static eu.domibus.core.spring.DomibusApplicationContextListener.SYNC_LOCK_KEY;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * @author Ion Perpegel
 * @since 5.0
 */
public class LockDaoIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(LockDaoIT.class);

    @Autowired
    private LockDao lockDao;

    @Test
    @Transactional
    public void findSyncLock() {
        final LockEntity lock = lockDao.findByLockKeyWithLock(SYNC_LOCK_KEY);
        assertNotNull(lock);
    }

    @Test
    @Transactional
    void doNotFindOtherLock() {
        Assertions.assertThrows(NoResultException.class, () -> lockDao.findByLockKeyWithLock("non-existent-lock"));
    }

}
