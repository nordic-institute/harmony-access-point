package eu.domibus.core.pmode.provider;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.ebms3.Ebms3Constants;
import eu.domibus.api.ebms3.MessageExchangePattern;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.property.DomibusProperty;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.Action;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.common.model.configuration.Service;
import eu.domibus.core.property.DomibusPropertyResourceHelperImpl;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.web.rest.PModeResource;
import eu.domibus.web.rest.ro.ValidationResponseRO;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY;
import static org.junit.jupiter.api.Assertions.assertEquals;


/**
 * @author Cosmin Baciu
 * @since 5.0.2
 */
public class CachingPmodeProviderTestIT extends AbstractTomcatTestIT {

    @Autowired
    protected PModeProviderFactoryImpl pModeProviderFactory;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    DomibusPropertyResourceHelperImpl configurationPropertyResourceHelper;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    PModeResource adminGui;

    @BeforeEach
    public void setUp() throws Exception {
        domibusPropertyProvider.setProperty(domainContextProvider.getCurrentDomain(), DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");
    }

    @AfterEach
    public void clean() {
        domibusPropertyProvider.setProperty(domainContextProvider.getCurrentDomain(), DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "false");
    }

    @Test
    public void testX() throws XmlProcessingException, IOException {
        String selfParty = "domibus-blue";
        uploadPMode();
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        List<String> list = pModeProvider.findPartiesByInitiatorServiceAndAction("domibus-blue", Ebms3Constants.TEST_SERVICE, Ebms3Constants.TEST_ACTION, getPushMeps());
        Assertions.assertEquals(2, list.size());
        Assertions.assertTrue(list.contains("domibus-red"));
        Assertions.assertTrue(list.contains("domibus-blue"));

        List<String> list2 = pModeProvider.findPartiesByResponderServiceAndAction("domibus-red", Ebms3Constants.TEST_SERVICE, Ebms3Constants.TEST_ACTION, getPushMeps());
        Assertions.assertEquals(2, list2.size());
        Assertions.assertTrue(list2.contains("domibus-red"));
        Assertions.assertTrue(list2.contains("domibus-blue"));
    }

    private List<MessageExchangePattern> getPushMeps() {
        List<MessageExchangePattern> meps = new ArrayList<>();
        meps.add(MessageExchangePattern.ONE_WAY_PUSH);
        meps.add(MessageExchangePattern.TWO_WAY_PUSH_PUSH);
        meps.add(MessageExchangePattern.TWO_WAY_PUSH_PULL);
        meps.add(MessageExchangePattern.TWO_WAY_PULL_PUSH);
        return meps;
    }

    @Test
    public void getMaxRetryTimeout_defaultRetryAwareness() throws Exception {
        // GIVEN
        uploadPMode();
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout(ProcessingType.PUSH);

        // THEN
        Assertions.assertEquals(12, maxRetryTimeout);
    }

    @Test
    public void getMaxRetryTimeout_customRetryAwareness() throws Exception {
        // GIVEN
        Map<String, String> replacements = new HashMap<>();
        replacements.put("retry=\".*\"", "retry=\"2;4;CONSTANT\"");
        uploadPMode(null, replacements);
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout(ProcessingType.PUSH);

        // THEN
        Assertions.assertEquals(2, maxRetryTimeout);
    }

    @Test
    public void getMaxRetryTimeout_noRetryAwareness() throws Exception {
        // GIVEN
        Map<String, String> replacements = new HashMap<>();
        replacements.put("retry=\".*\"", "");
        uploadPMode(null, replacements);
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout(ProcessingType.PUSH);

        // THEN
        Assertions.assertEquals(0, maxRetryTimeout);
    }
}
