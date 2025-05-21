package eu.domibus.test;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.util.DatabaseUtil;
import eu.domibus.core.scheduler.DomibusQuartzJobBean;
import org.springframework.stereotype.Service;
import org.springframework.test.util.ReflectionTestUtils;

@Service
public class ITQuartzService {

    protected final DomainService domainService;

    protected final DomainContextProvider domainContextProvider;

    protected final DatabaseUtil databaseUtil;

    protected final AuthUtils authUtils;

    public ITQuartzService(DomainService domainService,
                           DomainContextProvider domainContextProvider,
                           DatabaseUtil databaseUtil,
                           AuthUtils authUtils) {
        this.domainService = domainService;
        this.domainContextProvider = domainContextProvider;
        this.databaseUtil = databaseUtil;
        this.authUtils = authUtils;
    }

    public void initDomibusQuartzJobBean(DomibusQuartzJobBean bean) {
        ReflectionTestUtils.setField(bean, "domainContextProvider", domainContextProvider);
        ReflectionTestUtils.setField(bean, "domainService", domainService);
        ReflectionTestUtils.setField(bean, "databaseUtil", databaseUtil);
        ReflectionTestUtils.setField(bean, "authUtils", authUtils);
    }

}
