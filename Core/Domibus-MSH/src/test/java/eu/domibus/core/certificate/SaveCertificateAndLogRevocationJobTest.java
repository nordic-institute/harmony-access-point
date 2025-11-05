package eu.domibus.core.certificate;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.scheduler.DomibusQuartzStatusService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.crypto.MultiDomainCryptoServiceImpl;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.quartz.JobExecutionContext;

import java.security.KeyStore;
import java.util.function.BooleanSupplier;

/**
 * @author Soumya Chandran
 * @since 5.0
 */
@ExtendWith(JMockitExtension.class)
public class SaveCertificateAndLogRevocationJobTest {
    @Tested
    SaveCertificateAndLogRevocationJob saveCertificateAndLogRevocationJob;

    @Injectable
    private CertificateService certificateService;

    @Injectable
    private AuthUtils authUtils;

    @Injectable
    private DomainService domainService;

    @Injectable
    private DomainContextProvider domainContextProvider;

    @Injectable
    private DatabaseUtil databaseUtil;

    @Injectable
    private MultiDomainCryptoServiceImpl multiDomainCertificateProvider;

    @Injectable
    private DomibusQuartzStatusService domibusQuartzStatusService;

    @Test
    public void executeJob(@Mocked JobExecutionContext context, @Mocked Domain domain, @Mocked KeyStore trustStore, @Mocked KeyStore keyStore) {

        new Expectations() {{
            multiDomainCertificateProvider.getTrustStore(domain);
            result = trustStore;
            multiDomainCertificateProvider.getKeyStore(domain);
            result = keyStore;
        }};
        saveCertificateAndLogRevocationJob.executeJob(context, domain);

        new FullVerifications() {{
            certificateService.saveCertificateAndLogRevocation(trustStore, keyStore, (BooleanSupplier)any);
            certificateService.sendCertificateAlerts((BooleanSupplier)any);
        }};
    }

    @Test
    public void setQuartzJobSecurityContext() {

        saveCertificateAndLogRevocationJob.setQuartzJobSecurityContext();

        new FullVerifications() {{
            authUtils.setAuthenticationToSecurityContext("domibus-quartz", "domibus-quartz", AuthRole.ROLE_AP_ADMIN);
        }};
    }
}
