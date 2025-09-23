package eu.domibus.core.pmode.provider;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.cluster.SignalService;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.crypto.SecurityProfileHelper;
import eu.domibus.core.crypto.SecurityProfileProviderImpl;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.pull.MpcService;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.ConfigurationRawDAO;
import eu.domibus.core.pmode.multitenancy.MultiDomainPModeProvider;
import eu.domibus.core.pmode.validation.PModeValidationHelper;
import eu.domibus.core.pmode.validation.PModeValidationService;
import mockit.Expectations;
import mockit.FullVerifications;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import jakarta.persistence.EntityManager;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * @author François Gautier
 * @since 5.0
 */
@ExtendWith(JMockitExtension.class)
public class PModeProviderTest {
    private static final String VALID_PMODE_CONFIG_URI = "samplePModes/domibus-configuration-valid.xml";
    private static final String RED = "red_gw";
    private static final String BLUE = "blue_gw";
    private static final MessageExchangeConfiguration exchangeConfig = new MessageExchangeConfiguration("OAE", BLUE, RED, "testService1", "tc1Action", "pushTestcase1tc1Action");

    @Tested
    private PModeProvider pModeProvider;

    @Injectable
    protected ConfigurationDAO configurationDAO;

    @Injectable
    protected ConfigurationRawDAO configurationRawDAO;

    @Injectable
    protected EntityManager entityManager;

    @Injectable
    protected SignalService signalService;

    @Injectable
    protected DomainContextProvider domainContextProvider;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    XMLUtil xmlUtil;

    @Injectable
    PModeValidationService pModeValidationService;

    @Injectable
    private JAXBContext jaxbContextConfig;

    @Injectable
    private MpcService mpcService;

    @Injectable
    private DomibusLocalCacheService domibusLocalCacheService;

    @Injectable
    PModeValidationHelper pModeValidationHelper;

    @Injectable
    SecurityProfileProviderImpl securityProfileProvider;

    @Injectable
    SecurityProfileHelper securityProfileHelper;

    @Injectable
    protected PModeProviderFactoryImpl pModeProviderFactory;

    @Tested
    MultiDomainPModeProvider multiDomainPModeProvider;

    @Test
    public void test_checkSelfSending_DifferentAPs_False() throws Exception {
        final Configuration configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        final Party senderParty = getPartyFromConfiguration(configuration, BLUE);
        final Party receiverParty = getPartyFromConfiguration(configuration, RED);

        new Expectations() {{
            pModeProvider.getPartyByName(BLUE);
            result = receiverParty;

            pModeProvider.getPartyByName(RED);
            result = senderParty;

            domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_SELF_SENDING_VALIDATION_ACTIVE);
            result = true;
        }};

        //tested method
        boolean selfSendingFlag = pModeProvider.checkSelfSending(exchangeConfig);
        Assertions.assertFalse(selfSendingFlag, "expected result should be false");

        new FullVerifications() {
        };
    }

    @Test
    public void test_checkSelfSending_SameAPs_True() throws Exception {
        final MessageExchangeConfiguration exchangeConfig = new MessageExchangeConfiguration("OAE", BLUE, BLUE, "testService1", "tc1Action", "pushTestcase1tc1Action");

        final Configuration configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        final Party senderParty = getPartyFromConfiguration(configuration, BLUE);
        final Party receiverParty = getPartyFromConfiguration(configuration, BLUE);

        new Expectations() {{
            pModeProvider.getPartyByName(BLUE);
            result = receiverParty;

            pModeProvider.getPartyByName(BLUE);
            result = senderParty;

            domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_SELF_SENDING_VALIDATION_ACTIVE);
            result = true;
        }};

        //tested method
        boolean selfSendingFlag = pModeProvider.checkSelfSending(exchangeConfig);
        Assertions.assertTrue(selfSendingFlag, "expected result should be true");

        new FullVerifications() {
        };
    }

    @Test
    public void test_checkSelfSending_DifferentAPsSameEndpoint_True() throws Exception {
        final Configuration configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        final Party senderParty = getPartyFromConfiguration(configuration, BLUE);
        final Party receiverParty = getPartyFromConfiguration(configuration, RED);
        receiverParty.setEndpoint(senderParty.getEndpoint().toLowerCase());

        new Expectations() {{
            pModeProvider.getPartyByName(BLUE);
            result = receiverParty;

            pModeProvider.getPartyByName(RED);
            result = senderParty;

            domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_RECEIVER_SELF_SENDING_VALIDATION_ACTIVE);
            result = true;
        }};

        //tested method
        boolean selfSendingFlag = pModeProvider.checkSelfSending(exchangeConfig);
        Assertions.assertTrue(selfSendingFlag, "expected result should be true");

        new FullVerifications() {
        };
    }


    public Configuration loadSamplePModeConfiguration(String samplePModeFileRelativeURI) throws JAXBException, NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        InputStream xmlStream = getClass().getClassLoader().getResourceAsStream(samplePModeFileRelativeURI);
        JAXBContext jaxbContext = JAXBContext.newInstance(Configuration.class);

        Unmarshaller unmarshaller = jaxbContext.createUnmarshaller();
        Configuration configuration = (Configuration) unmarshaller.unmarshal(xmlStream);
        Method m = configuration.getClass().getDeclaredMethod("preparePersist");
        m.setAccessible(true);
        m.invoke(configuration);

        return configuration;
    }

    public LegConfiguration getLegFromConfiguration(Configuration configuration, String legName) {
        LegConfiguration result = null;
        for (LegConfiguration legConfiguration1 : configuration.getBusinessProcesses().getLegConfigurations()) {
            if (StringUtils.equalsIgnoreCase(legName, legConfiguration1.getName())) {
                result = legConfiguration1;
            }
        }
        return result;
    }


    public Party getPartyFromConfiguration(Configuration configuration, String partyName) {
        Party result = null;
        for (Party party : configuration.getBusinessProcesses().getParties()) {
            if (StringUtils.equalsIgnoreCase(partyName, party.getName())) {
                result = party;
            }
        }
        return result;
    }

}
