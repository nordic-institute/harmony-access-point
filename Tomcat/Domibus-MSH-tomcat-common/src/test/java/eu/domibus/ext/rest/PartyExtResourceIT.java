package eu.domibus.ext.rest;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.DomibusTaskExecutor;
import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.ConfigurationRaw;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.ConfigurationRawDAO;
import eu.domibus.ext.domain.*;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The complete rest endpoint integration tests
 */
@Transactional
public class PartyExtResourceIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(PartyExtResourceIT.class);

    // The endpoints to test
    public static final String TEST_ENDPOINT_RESOURCE = "/ext/party";
    public static final String TEST_ENDPOINT_RESOURCE_PROCESSES = TEST_ENDPOINT_RESOURCE + "/processes";
    public static final String TEST_ENDPOINT_RESOURCE_CERTIFICATE = TEST_ENDPOINT_RESOURCE + "/{partyName}/certificate";

    private static final String PMODE_TEMPLATE = "dataset/pmode/PModeTemplate.xml";

    private static final String OWN_VERSION_DESCRIPTION = "party ext resource fixture configuration";

    /**
     * Emitted once every check of the teardown has passed, and nowhere else. A teardown that runs
     * on a case which is already failing cannot be judged by the count of reds, so what says it
     * discharged its responsibility has to be a mark it prints itself.
     */
    private static final String TEARDOWN_VERIFIED = "[party-fixture] teardown verified";

    private MockMvc mockMvc;

    @Autowired
    private WebApplicationContext webAppContext;

    @Autowired
    DomibusTaskExecutor domainTaskExecutor;

    @Autowired
    private ConfigurationDAO configurationDAO;

    @Autowired
    private ConfigurationRawDAO configurationRawDAO;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;

    /**
     * The archive as it stood before this fixture installed anything, and the arming of the
     * teardown in one value. While it is null the teardown does nothing, because without the
     * capture it cannot tell a version this fixture created from one it inherited. It is set once
     * the capture has completed and before the first mutation, so an installation that fails is
     * covered too.
     */
    private List<ArchivedConfiguration> preexistingArchive;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webAppContext)
                .build();
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Test
    public void getParties() throws Exception {
        uploadPMode(SERVICE_PORT);

        PartyFilterRequestDTO partyFilterRequestDTO = new PartyFilterRequestDTO();

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_RESOURCE)
                        .content(asJsonString(partyFilterRequestDTO))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<PartyDTO> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(2, resultList.size());
    }

    /**
     * Runs outside the test transaction, its preparation included. The party mutations reach the
     * store mutation boundary, which refuses an operation arriving inside an open transaction
     * because its read view predates the lock, so a case that holds one can never exercise them.
     *
     * <p>What the case leaves behind is bounded rather than undone. It installs a version and
     * deletes no inherited one, the teardown removes the versions it created except the last one
     * the database confirmed, and every inherited version is checked intact. The active
     * configuration and the provider's cached copy are deliberately not put back, because every
     * consumer of the active configuration installs its own.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void addAndRemoveParty() throws Exception {
        preexistingArchive = capturePreexistingArchive();
        installOwnConfiguration();

        PartyDTO partyDTO = new PartyDTO();
        partyDTO.setName("newParty");
        PartyIdentifierDTO partyIdentifierDTO = new PartyIdentifierDTO();
        partyIdentifierDTO.setPartyId("partyId");
        PartyIdentifierTypeDTO partyIdType = new PartyIdentifierTypeDTO();
        partyIdType.setName("partyTypeName");
        partyIdType.setValue("partyTypeValue");
        partyIdentifierDTO.setPartyIdType(partyIdType);
        partyDTO.setIdentifiers(Arrays.asList(partyIdentifierDTO));
        partyDTO.setEndpoint("endPoint");
        partyDTO.setUserName("userName");

        // when
        MvcResult result = mockMvc.perform(post(TEST_ENDPOINT_RESOURCE)
                        .content(asJsonString(partyDTO))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = objectMapper.readValue(result.getResponse().getContentAsString(), String.class);
        Assertions.assertEquals("Party having partyName=[" + partyDTO.getName() + "] created successfully!", content);

        partyDTO.setEndpoint("endPoint2");
        // when
        MvcResult resultUpdate = mockMvc.perform(put(TEST_ENDPOINT_RESOURCE)
                        .content(asJsonString(partyDTO))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String contentUpdate = objectMapper.readValue(resultUpdate.getResponse().getContentAsString(), String.class);
        Assertions.assertEquals("Party having partyName=[" + partyDTO.getName() + "] has been successfully updated", contentUpdate);

        // when
        MvcResult resultDelete = mockMvc.perform(delete(TEST_ENDPOINT_RESOURCE)
                        .param("partyName", partyDTO.getName())
                        .content(asJsonString(partyDTO))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .with(csrfCookie()))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String contentDelete = objectMapper.readValue(resultDelete.getResponse().getContentAsString(), String.class);
        Assertions.assertEquals("Party having partyName=[" + partyDTO.getName() + "] has been successfully deleted", contentDelete);
    }

    @Test
    public void getProcesses() throws Exception {
        uploadPMode(SERVICE_PORT);

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_RESOURCE_PROCESSES)
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        List<ProcessDTO> resultList = objectMapper.readValue(content, List.class);
        Assertions.assertEquals(3, resultList.size());
    }

    @Test
    @Disabled("EDELIVERY-6896")
    public void getCertificate() throws Exception {
        uploadPMode(SERVICE_PORT);

        // when
        MvcResult result = mockMvc.perform(get(TEST_ENDPOINT_RESOURCE_CERTIFICATE, "blue_gw")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD)))
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        // then
        String content = result.getResponse().getContentAsString();
        TrustStoreDTO resultObject = objectMapper.readValue(content, TrustStoreDTO.class);
        Assertions.assertNotNull(resultObject);
    }

    /**
     * Runs for every case and acts only for the one that captured, because the capture is what
     * makes a version this fixture created distinguishable from an inherited one.
     *
     * <p>Nothing here is caught. A teardown that fails is a result of the run, and JUnit reports
     * it beside whatever the case itself raised, which is what allows a second failure to be ruled
     * out instead of assumed absent.
     */
    @AfterEach
    public void removeOwnArchiveVersionsAndVerifyTheInheritedOnes() {
        if (preexistingArchive == null) {
            return;
        }
        Long survivor = transactionTemplate.execute(status -> removeOwnVersionsKeepingTheLastConfirmed());
        transactionTemplate.executeWithoutResult(status -> {
            assertOnlyTheLastConfirmedOwnVersionSurvives(survivor);
            assertInheritedVersionsIntact();
        });
        LOG.info("{}: own version kept [{}], {} inherited versions intact",
                TEARDOWN_VERIFIED, survivor, preexistingArchive.size());
    }

    /**
     * The archive as the database holds it now, by both of the reads that takes. The rows carry
     * the content, because the XML column is not audited and the listing therefore cannot carry
     * it, and the listing carries the author, which lives nowhere else.
     *
     * <p>The set of versions comes from the rows and not from the listing. The listing is derived
     * from the audit, so a row it did not report would look to the teardown like a version this
     * fixture had created, and the teardown would delete an inherited version. Taking the rows as
     * the truth about what exists makes that impossible.
     */
    private List<ArchivedConfiguration> capturePreexistingArchive() {
        return transactionTemplate.execute(status -> {
            Map<Long, PModeArchiveInfo> listedVersions = listArchiveByIdentifier();
            return configurationRawDAO.findAll().stream()
                    .map(version -> new ArchivedConfiguration(
                            version.getEntityId(),
                            version.getConfigurationDate().getTime(),
                            authorOf(listedVersions, version.getEntityId()),
                            version.getDescription(),
                            version.getXml()))
                    .collect(Collectors.toList());
        });
    }

    private Map<Long, PModeArchiveInfo> listArchiveByIdentifier() {
        return configurationRawDAO.getDetailedConfigurationRaw().stream()
                .collect(Collectors.toMap(PModeArchiveInfo::getId, version -> version));
    }

    /**
     * The author the listing gives a version, or null when the listing does not report it at all.
     * Captured and checked through the same expression, so a version that leaves the listing is
     * caught by the same assertion as one whose author changed.
     */
    private String authorOf(Map<Long, PModeArchiveInfo> listedVersions, long identifier) {
        PModeArchiveInfo listed = listedVersions.get(identifier);
        return listed == null ? null : listed.getUsername();
    }

    /**
     * The configuration this case needs, installed the way the shared helper installs one minus
     * its first act. That helper begins by deleting the version in force, and an inherited version
     * is not this fixture's to delete. The bytes are the same template the helper reads, which
     * already carries the port the shared preparation would have substituted for itself.
     *
     * <p>The transaction is explicit and commits here, so the requests that follow meet the
     * configuration rather than a state visible only to this thread.
     */
    private void installOwnConfiguration() throws IOException, XmlProcessingException {
        byte[] pModeBytes;
        try (InputStream template = new ClassPathResource(PMODE_TEMPLATE).getInputStream()) {
            pModeBytes = IOUtils.toByteArray(template);
        }
        Configuration configuration = pModeProvider.getPModeConfiguration(pModeBytes);
        transactionTemplate.executeWithoutResult(status -> {
            configurationDAO.updateConfiguration(configuration);
            ConfigurationRaw ownVersion = new ConfigurationRaw();
            ownVersion.setConfigurationDate(Calendar.getInstance().getTime());
            ownVersion.setXml(pModeBytes);
            ownVersion.setDescription(OWN_VERSION_DESCRIPTION);
            configurationRawDAO.create(ownVersion);
            configurationDAO.flush();
            pModeProvider.refresh();
        });
    }

    /**
     * Removes the versions this fixture created and keeps the last one the database confirmed.
     *
     * <p>Which one that is comes from the persisted state and never from which requests answered
     * well, because an error can reach the caller after the commit that produced a version. The
     * order is the one the Access Point uses to decide which version is current: latest date first,
     * and the higher identifier when two share a date.
     *
     * <p>If nothing of this fixture's was confirmed, there is nothing to remove and no survivor to
     * invent. The inherited versions are never candidates.
     *
     * @return the identifier of the version kept, or null when this fixture confirmed none
     */
    private Long removeOwnVersionsKeepingTheLastConfirmed() {
        List<ConfigurationRaw> ownVersions = ownVersionsLastConfirmedFirst();
        ownVersions.stream().skip(1).forEach(configurationRawDAO::delete);
        return ownVersions.isEmpty() ? null : ownVersions.get(0).getEntityId();
    }

    private List<ConfigurationRaw> ownVersionsLastConfirmedFirst() {
        Set<Long> inheritedIdentifiers = preexistingArchive.stream()
                .map(ArchivedConfiguration::id)
                .collect(Collectors.toSet());
        return configurationRawDAO.findAll().stream()
                .filter(version -> !inheritedIdentifiers.contains(version.getEntityId()))
                .sorted(Comparator.comparing(ConfigurationRaw::getConfigurationDate)
                        .thenComparingLong(ConfigurationRaw::getEntityId)
                        .reversed())
                .collect(Collectors.toList());
    }

    /**
     * What the removal actually left, read fresh after it committed rather than taken from the
     * decision that produced it. A teardown that selected a survivor and failed to delete the rest
     * would otherwise report success on its own intention.
     */
    private void assertOnlyTheLastConfirmedOwnVersionSurvives(Long survivor) {
        List<Long> surviving = ownVersionsLastConfirmedFirst().stream()
                .map(ConfigurationRaw::getEntityId)
                .collect(Collectors.toList());
        List<Long> expected = survivor == null ? List.of() : List.of(survivor);
        Assertions.assertEquals(expected, surviving,
                "the fixture must leave exactly the version the database confirmed last");
    }

    /**
     * Identity, content and metadata of every inherited version, read fresh after the removal has
     * committed. Both reads are needed again here for the same reason the capture needed them.
     */
    private void assertInheritedVersionsIntact() {
        Map<Long, PModeArchiveInfo> listedVersions = listArchiveByIdentifier();
        for (ArchivedConfiguration inherited : preexistingArchive) {
            ConfigurationRaw row = configurationRawDAO.getConfigurationRaw(inherited.id());
            Assertions.assertNotNull(row, "the inherited archive version [" + inherited.id() + "] is gone");
            Assertions.assertEquals(inherited.configurationDate(), row.getConfigurationDate().getTime(),
                    "the date of the inherited archive version [" + inherited.id() + "] moved");
            Assertions.assertEquals(inherited.description(), row.getDescription(),
                    "the description of the inherited archive version [" + inherited.id() + "] moved");
            Assertions.assertArrayEquals(inherited.xml(), row.getXml(),
                    "the content of the inherited archive version [" + inherited.id() + "] moved");
            Assertions.assertEquals(inherited.username(), authorOf(listedVersions, inherited.id()),
                    "the author of the inherited archive version [" + inherited.id() + "] moved");
        }
    }

    /**
     * One archived version as it stood before this fixture ran. The date is held as an instant
     * because the row and the listing can hand back different date subtypes for the same moment,
     * and those do not compare equal to one another.
     */
    private record ArchivedConfiguration(long id, long configurationDate, String username, String description,
                                         byte[] xml) {
    }

}
