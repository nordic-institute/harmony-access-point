package eu.domibus.core.message.splitandjoin;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.provider.PModeProvider;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.JobExecutionContext;

import java.util.function.BooleanSupplier;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@ExtendWith(JMockitExtension.class)
public class SplitAndJoinExpirationWorkerTest {

    @Tested
    SplitAndJoinExpirationWorker splitAndJoinExpirationWorker;

    @Injectable
    protected SplitAndJoinService splitAndJoinService;

    @Injectable
    private ConfigurationDAO configurationDAO;

    @Injectable
    private AuthUtils authUtils;

    @Injectable
    protected DomainService domainService;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    private DatabaseUtil databaseUtil;

    @Injectable
    PModeProvider pModeProvider;

    @Injectable
    private DomibusQuartzStatusService domibusQuartzStatusService;

    @Test
    public void executeJob(@Injectable JobExecutionContext context, @Injectable Domain domain) {
        new Expectations() {{
            configurationDAO.configurationExists();
            result = true;

            pModeProvider.hasLegWithSplittingConfiguration();
            result = true;
        }};

        splitAndJoinExpirationWorker.executeJob(context, domain);

        new Verifications() {{
            splitAndJoinService.handleExpiredGroups((BooleanSupplier)any);
        }};
    }

    @Test
    public void setQuartzJobSecurityContext() {

        splitAndJoinExpirationWorker.setQuartzJobSecurityContext();

        new FullVerifications() {{
            authUtils.setAuthenticationToSecurityContext("splitAndJoinExpiration_user", "splitAndJoinExpiration_password");
        }};
    }
}
