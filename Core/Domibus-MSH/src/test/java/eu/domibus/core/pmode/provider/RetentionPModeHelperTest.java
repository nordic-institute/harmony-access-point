package eu.domibus.core.pmode.provider;

import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.Mpc;
import eu.domibus.core.ebms3.EbMS3Exception;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.StringUtils.equalsIgnoreCase;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.lenient;

/**
 * @author Arun Raj, Soumya Chandran
 * @since 3.3
 */
@ExtendWith(MockitoExtension.class)
public class RetentionPModeHelperTest {

    private static final String VALID_PMODE_CONFIG_URI = "samplePModes/domibus-configuration-valid.xml";
    private static final String TEST_RETENTION_PMODE_CONFIG_URI = "samplePModes/domibus-pmode-retention.xml";
    private static final String DEFAULT_MPC_URI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMpc";
    private static final String ANOTHER_MPC_URI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/anotherMpc";
    private static final String DEFAULTMPC = "defaultMpc";
    private static final String ANOTHERMPC = "anotherMpc";
    private static final String NONEXISTANTMPC = "NonExistantMpc";


    @Mock
    PModeProvider pModeProvider;

    @InjectMocks
    RetentionPModeHelper retentionPModeHelper;

    Configuration configuration;

    private Mpc getMockMpc(String mpcURI) {
        return configuration.getMpcs().stream()
                .filter(mpc -> equalsIgnoreCase(mpc.getQualifiedName(), mpcURI)).findFirst().orElse(null);
    }

    private List<String> getMockMpcList() {
        return configuration.getMpcs().stream().map(mpc -> mpc.getQualifiedName()).collect(Collectors.toList());
    }

    private Configuration loadSamplePModeConfiguration(String samplePModeFileRelativeURI) throws JAXBException, NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        InputStream xmlStream = getClass().getClassLoader().getResourceAsStream(samplePModeFileRelativeURI);
        JAXBContext jaxbContext = JAXBContext.newInstance(Configuration.class);

        Unmarshaller unmarshaller = jaxbContext.createUnmarshaller();
        configuration = (Configuration) unmarshaller.unmarshal(xmlStream);
        Method m = configuration.getClass().getDeclaredMethod("preparePersist");
        m.setAccessible(true);
        m.invoke(configuration);

        return configuration;
    }

    @Test
    public void testGetRetentionDownloadedByMpcURI() throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception {
        configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(ANOTHERMPC)).thenReturn(getMockMpc(ANOTHERMPC));

        assertEquals(0, retentionPModeHelper.getRetentionDownloadedByMpcURI(ANOTHERMPC.toLowerCase()));
    }

    @Test
    public void testGetRetentionUndownloadedByMpcURI() throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception {
        configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(DEFAULT_MPC_URI)).thenReturn(getMockMpc(DEFAULT_MPC_URI));

        assertEquals(-1, retentionPModeHelper.getRetentionUndownloadedByMpcURI(NONEXISTANTMPC));
    }

    @Test
    public void testGetRetentionSentByMpcURI() throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception {
        configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(DEFAULT_MPC_URI)).thenReturn(getMockMpc(DEFAULT_MPC_URI));

        Assertions.assertEquals(-1, retentionPModeHelper.getRetentionSentByMpcURI(NONEXISTANTMPC));
        Assertions.assertEquals(-1, retentionPModeHelper.getRetentionSentByMpcURI(DEFAULT_MPC_URI));
    }


    @Test
    public void getRetentionMaxBatchByMpcURI() throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception {
        configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(DEFAULT_MPC_URI)).thenReturn(getMockMpc(DEFAULT_MPC_URI));

        Assertions.assertEquals(10, retentionPModeHelper.getRetentionMaxBatchByMpcURI(NONEXISTANTMPC, 10));
        Assertions.assertEquals(10, retentionPModeHelper.getRetentionMaxBatchByMpcURI(DEFAULT_MPC_URI, 10));
    }

    @Test
    public void isDeleteMessageMetadataByMpcURI() throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception {
        configuration = loadSamplePModeConfiguration(VALID_PMODE_CONFIG_URI);
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(DEFAULT_MPC_URI)).thenReturn(getMockMpc(DEFAULT_MPC_URI));

        Assertions.assertFalse(retentionPModeHelper.isDeleteMessageMetadataByMpcURI(NONEXISTANTMPC));
        Assertions.assertFalse(retentionPModeHelper.isDeleteMessageMetadataByMpcURI(DEFAULT_MPC_URI));
    }

    @Test
    public void getRetentionSentSuccessByMpcURI() throws Exception {
        // GIVEN
        configuration = loadSamplePModeConfiguration(TEST_RETENTION_PMODE_CONFIG_URI);
        String mpcURI = DEFAULT_MPC_URI;
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(mpcURI)).thenReturn(getMockMpc(mpcURI));

        // WHEN
        int retentionValue = retentionPModeHelper.getRetentionSentSuccessByMpcURI(mpcURI);

        // THEN
        Assertions.assertEquals(5, retentionValue);
    }

    @Test
    public void getRetentionWithoutSentFailureByMpcURI() throws Exception {
        // GIVEN
        configuration = loadSamplePModeConfiguration(TEST_RETENTION_PMODE_CONFIG_URI);
        String mpcURI = DEFAULT_MPC_URI;
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(mpcURI)).thenReturn(getMockMpc(mpcURI));

        // WHEN
        int retentionValue = retentionPModeHelper.getRetentionSentFailureByMpcURI(mpcURI);

        // retention_sent_failure is not set in the pmode, so will return retention_sent value
        Assertions.assertEquals(-1, retentionValue);
    }

    @Test
    public void getRetentionWithSentFailureByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention_sent_failure.xml";
        configuration = loadSamplePModeConfiguration("samplePModes/" + pmodeName);
        String mpcURI = DEFAULT_MPC_URI;
        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(mpcURI)).thenReturn(getMockMpc(mpcURI));

        // WHEN
        int retentionValue = retentionPModeHelper.getRetentionSentFailureByMpcURI(mpcURI);

        // retention_sent_failure is  set in the pmode, so will return retention_sent_failure value
        Assertions.assertEquals(10, retentionValue);
    }

    @Test
    public void getRetentionSentByMpcURI() throws Exception {
        // GIVEN
        String pmodeName = "domibus-pmode-retention.xml";
        String mpcURI = "http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultMPC";
        configuration = loadSamplePModeConfiguration("samplePModes/" + pmodeName);

        lenient().when(pModeProvider.getMpcURIList()).thenReturn(getMockMpcList());
        lenient().when(pModeProvider.findMpc(mpcURI)).thenReturn(getMockMpc(mpcURI));

        // WHEN
        int retentionValue = retentionPModeHelper.getRetentionSentByMpcURI(mpcURI);

        // THEN
        Assertions.assertEquals(4, retentionValue);
    }

}
