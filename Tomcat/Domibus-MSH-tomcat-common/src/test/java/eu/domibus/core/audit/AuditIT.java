package eu.domibus.core.audit;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.user.ui.User;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.PersistenceContext;

/**
 * @author Thomas Dussart
 * @since 4.0
 */
@Transactional
public class AuditIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AuditIT.class);

    @PersistenceContext
    private jakarta.persistence.EntityManager em;

    @BeforeEach
    public void setup() {
        LOG.putMDC(DomibusLogger.MDC_USER, "test_user");
    }

    //just inserting audited entity to verify that envers does not cause any problems.
    @Test
    @Transactional
    public void testSaveEntity() {
        User user = new User();
        user.setUserName("Test33");
        user.setEmail("dussart.thomas@gmail.com");
        user.setPassword("test");
        user.setActive(true);
        em.persist(user);
        //TODO add the other entities here.(Configuration/Message filter)
    }

}
