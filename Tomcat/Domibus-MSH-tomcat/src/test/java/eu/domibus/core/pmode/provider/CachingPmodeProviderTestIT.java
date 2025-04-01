package eu.domibus.core.pmode.provider;

import eu.domibus.AbstractTomcatTestIT;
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
        Assertions.assertEquals(1, list.size());
        Assertions.assertTrue(list.contains("domibus-red"));

        List<String> list2 = pModeProvider.findPartiesByResponderServiceAndAction("domibus-red", Ebms3Constants.TEST_SERVICE, Ebms3Constants.TEST_ACTION, getPushMeps());
        Assertions.assertEquals(1, list2.size());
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
    public void checkMpcMismatch() {
        LegConfiguration legConfiguration = new LegConfiguration();
        legConfiguration.setName("leg1");
        final Mpc mpc = new Mpc();
        mpc.setQualifiedName("defaultMpc1");
        legConfiguration.setDefaultMpc(mpc);
        LegFilterCriteria legFilterCriteria = new LegFilterCriteria(null, null, null, null, null, null, null, null, "defaultMpc");
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        String DOMIBUS_PMODE_LEGCONFIGURATION_MPC_VALIDATION_ENABLED = "domibus.pmode.legconfiguration.mpc.validation.enabled";
        DomibusProperty initialValue = configurationPropertyResourceHelper.getProperty(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_VALIDATION_ENABLED);
        configurationPropertyResourceHelper.setPropertyValue(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_VALIDATION_ENABLED, true, "true");
        boolean matchedMpc = pmodeProvider.checkMpcMismatch(legConfiguration, legFilterCriteria);
        Assertions.assertFalse(matchedMpc);
        configurationPropertyResourceHelper.setPropertyValue(DOMIBUS_PMODE_LEGCONFIGURATION_MPC_VALIDATION_ENABLED, true, initialValue.getValue());
    }

    @Test
    public void filterMatchingLegConfigurations() {
        LegConfiguration legConfiguration1 = new LegConfiguration();
        LegConfiguration legConfiguration2 = new LegConfiguration();

        List<eu.domibus.common.model.configuration.Process> matchingProcessesList = new ArrayList<>();
        eu.domibus.common.model.configuration.Process process = new eu.domibus.common.model.configuration.Process();
        process.setName("tc1Process");
        LinkedHashSet<LegConfiguration> candidateLegs = new LinkedHashSet<>();

        legConfiguration1.setName("leg0");
        final Mpc mpc1 = new Mpc();
        mpc1.setQualifiedName("defaultMpc");
        legConfiguration1.setDefaultMpc(mpc1);
        final Service service1 = new Service();
        service1.setName("testService0");
        service1.setValue("bdx:noprocess");
        service1.setServiceType("tc0");
        legConfiguration1.setService(service1);

        Action action1 = new Action();
        action1.setName("tc0Action");
        legConfiguration1.setAction(action1);

        legConfiguration2.setName("leg1");
        final Mpc mpc2 = new Mpc();
        mpc2.setQualifiedName("defaultMpc");
        legConfiguration2.setDefaultMpc(mpc2);
        final Service service2 = new Service();
        service2.setName("testService");
        service2.setValue("bdx:noprocess");
        service2.setServiceType("tc1");
        legConfiguration2.setService(service2);
        Action action2 = new Action();
        action2.setName("tc1Action");
        legConfiguration2.setAction(action2);

        candidateLegs.add(legConfiguration1);
        candidateLegs.add(legConfiguration2);
        process.setLegs(candidateLegs);
        matchingProcessesList.add(process);

        LegFilterCriteria legFilterCriteria = new LegFilterCriteria(null, null, null, null, null, "testService", "tc1Action", null, "defaultMpc");
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        Set<LegConfiguration> legConfigurationList = pmodeProvider.filterMatchingLegConfigurations(matchingProcessesList, legFilterCriteria);

        Assertions.assertEquals(1, legConfigurationList.size());
        Assertions.assertEquals("tc1Action", legConfigurationList.iterator().next().getAction().getName());
    }

    @Test
    public void getMaxRetryTimeout_defaultRetryAwareness() throws Exception {
        // GIVEN
        uploadPMode();
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout();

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
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout();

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
        int maxRetryTimeout = pModeProvider.getMaxRetryTimeout();

        // THEN
        Assertions.assertEquals(0, maxRetryTimeout);
    }


    @Test
    public void getRetentionSentSuccessByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention.xml";
        String mpcURI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";

        InputStream is = getClass().getClassLoader().getResourceAsStream("samplePModes/" + pmodeName);
        MultipartFile pModeContent = new MockMultipartFile("domibus-pmode-retention", pmodeName, "text/xml", IOUtils.toByteArray(is));
        try {
            ValidationResponseRO response = adminGui.uploadPMode(pModeContent, "description");
            assertEquals("PMode file has been successfully uploaded.", response.getMessage());
        } catch (PModeValidationException ex) {
            assertEquals(0, ex.getIssues().size());

        }
        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int retentionValue = pModeProvider.getRetentionSentSuccessByMpcURI(mpcURI);

        // THEN
        Assertions.assertEquals(5, retentionValue);
    }

    @Test
    public void getRetentionWithoutSentFailureByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention.xml";
        String mpcURI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";
        InputStream is = getClass().getClassLoader().getResourceAsStream("samplePModes/" + pmodeName);
        MultipartFile pModeContent = new MockMultipartFile("domibus-pmode-retention", pmodeName, "text/xml", IOUtils.toByteArray(is));
        try {
            ValidationResponseRO response = adminGui.uploadPMode(pModeContent, "description");
            assertEquals("PMode file has been successfully uploaded.", response.getMessage());
        } catch (PModeValidationException ex) {
            assertEquals(0, ex.getIssues().size());

        }

        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int retentionValue = pModeProvider.getRetentionSentFailureByMpcURI(mpcURI);

        // retention_sent_failure is not set in the pmode, so will return retention_sent value
        Assertions.assertEquals(4, retentionValue);
    }

    @Test
    public void getRetentionWithSentFailureByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention_sent_failure.xml";
        String mpcURI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";
        InputStream is = getClass().getClassLoader().getResourceAsStream("samplePModes/" + pmodeName);
        MultipartFile pModeContent = new MockMultipartFile("domibus-pmode-retention_sent_failure", pmodeName, "text/xml", IOUtils.toByteArray(is));
        try {
            ValidationResponseRO response = adminGui.uploadPMode(pModeContent, "description");
            assertEquals("PMode file has been successfully uploaded.", response.getMessage());
        } catch (PModeValidationException ex) {
            assertEquals(0, ex.getIssues().size());

        }

        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int retentionValue = pModeProvider.getRetentionSentFailureByMpcURI(mpcURI);

        // retention_sent_failure is  set in the pmode, so will return retention_sent_failure value
        Assertions.assertEquals(10, retentionValue);
    }


    @Test
    public void getRetentionSentByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention.xml";
        String mpcURI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";
        InputStream is = getClass().getClassLoader().getResourceAsStream("samplePModes/" + pmodeName);
        MultipartFile pModeContent = new MockMultipartFile("domibus-pmode-retention", pmodeName, "text/xml", IOUtils.toByteArray(is));
        try {
            ValidationResponseRO response = adminGui.uploadPMode(pModeContent, "description");
            assertEquals("PMode file has been successfully uploaded.", response.getMessage());
        } catch (PModeValidationException ex) {
            assertEquals(0, ex.getIssues().size());

        }

        final CachingPModeProvider pmodeProvider = (CachingPModeProvider) pModeProviderFactory.createDomainPModeProvider(domainContextProvider.getCurrentDomain());

        // WHEN
        int retentionValue = pModeProvider.getRetentionSentByMpcURI(mpcURI);

        // THEN
        Assertions.assertEquals(4, retentionValue);
    }
}
