package eu.domibus.test;

import eu.domibus.api.model.UserMessageLog;
import eu.domibus.api.model.UserMessageLogDto;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.proxy.DomibusProxyService;
import eu.domibus.core.message.UserMessageDefaultService;
import eu.domibus.core.message.UserMessageDefaultServiceHelper;
import eu.domibus.core.message.UserMessageLogDao;
import eu.domibus.core.pmode.ConfigurationDAO;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.core.spring.DomibusApplicationContextListener;
import eu.domibus.core.spring.DomibusRootConfiguration;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.DomibusMTTestDatasourceConfiguration;
import eu.domibus.web.spring.DomibusWebConfiguration;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.util.SocketUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 5.0
 */
@WebAppConfiguration
@ExtendWith(SpringExtension.class)
@ContextConfiguration(initializers = PropertyOverrideContextInitializer.class,
        classes = {DomibusRootConfiguration.class, DomibusWebConfiguration.class,
                DomibusMTTestDatasourceConfiguration.class, DomibusTestMocksConfiguration.class})
public abstract class AbstractIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractIT.class);

    @Autowired
    protected UserMessageDefaultServiceHelper userMessageDefaultServiceHelper;

    @Autowired
    protected UserMessageDefaultService userMessageDefaultService;

    @Autowired
    protected UserMessageLogDao userMessageLogDao;

    @Autowired
    protected PModeProvider pModeProvider;

    @Autowired
    protected ConfigurationDAO configurationDAO;

    @Autowired
    protected DomainContextProvider domainContextProvider;

    @Autowired
    protected DomibusProxyService domibusProxyService;

    @Autowired
    DomibusApplicationContextListener domibusApplicationContextListener;

    @Autowired
    protected DomibusConditionUtil domibusConditionUtil;
    @Autowired
    protected ConfigurableEnvironment environment;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    private static boolean springContextInitialized = false;

    @BeforeAll
    public static void init() throws IOException {
        final File domibusConfigLocation = new File("target/test-classes");
        String absolutePath = domibusConfigLocation.getAbsolutePath();
        System.setProperty("domibus.config.location", absolutePath);

        copyActiveMQFile(domibusConfigLocation);
        copyResourceFolder(domibusConfigLocation, "abstractIT/keystores", "keystores");
        copyResourceFolder(domibusConfigLocation, "abstractIT/policies", "policies");
        copyDomibusProperties(domibusConfigLocation);
        copyDomainResourceFolders(domibusConfigLocation);

        FileUtils.deleteDirectory(new File("target/temp"));

        //we are using randomly available port in order to allow run in parallel
        int activeMQConnectorPort = SocketUtils.findAvailableTcpPort(2000, 3100);
        int activeMQBrokerPort = SocketUtils.findAvailableTcpPort(61616, 62690);
        System.setProperty(DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_CONNECTOR_PORT, String.valueOf(activeMQConnectorPort)); // see EDELIVERY-10294 and check if this can be removed
        System.setProperty(DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_TRANSPORT_CONNECTOR_URI, "vm://localhost:" + activeMQBrokerPort + "?broker.persistent=false&create=false"); // see EDELIVERY-10294 and check if this can be removed
        LOG.info("activeMQBrokerPort=[{}]", activeMQBrokerPort);
    }

    @BeforeEach
    public void initInstance() {
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(
                        "test_user",
                        "test_password",
                        Collections.singleton(new SimpleGrantedAuthority(eu.domibus.api.security.AuthRole.ROLE_ADMIN.name()))));

        domibusConditionUtil.waitUntilDatabaseIsInitialized();

        if (!springContextInitialized) {
            LOG.info("Executing the ApplicationContextListener initialization");
            try {
                domibusApplicationContextListener.initializeForTests();
            } catch (Exception ex) {
                LOG.warn("Domibus Application Context initialization failed", ex);
            } finally {
                springContextInitialized = true;
            }
        }
        domainContextProvider.setCurrentDomain(DomainService.DEFAULT_DOMAIN);
    }

    private static void copyDomibusProperties(File domibusConfigLocation) throws IOException {
        final File destDomibusPropertiesFile = new File(domibusConfigLocation, "domibus.properties");
        try (InputStream inputStream = ResourceLoader.class.getClassLoader().getResourceAsStream("abstractIT/domibus.properties")) {
            if (inputStream != null) {
                Files.copy(inputStream, destDomibusPropertiesFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void copyActiveMQFile(File domibusConfigLocation) throws IOException {
        final File internalDirectory = new File(domibusConfigLocation, "internal");
        FileUtils.forceMkdir(internalDirectory);
        final File destActiveMQ = new File(internalDirectory, "activemq.xml");
        try (InputStream inputStream = ResourceLoader.class.getClassLoader().getResourceAsStream("abstractIT/activemq.xml")) {
            if (inputStream != null) {
                Files.copy(inputStream, destActiveMQ.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void copyDomainResourceFolders(File domibusConfigLocation) throws IOException {
        final String[] folders = {"domains",
                "domains/default", "domains/default/encrypt", "domains/default/keystores",
                "domains/red", "domains/red/encrypt", "domains/red/keystores"};

        for (String folder : folders) {
            copyResourceFolder(domibusConfigLocation, folder, folder);
        }
    }

    public static void copyResourceFolder(File domibusConfigLocation, String resourceFolder, String destFolder) throws IOException {
        final File destDirectory = new File(domibusConfigLocation, destFolder);
        FileUtils.forceMkdir(destDirectory);
        final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        final Resource[] resourceList = resolver.getResources("classpath*:" + resourceFolder + "/*");
        for (Resource resource : resourceList) {
            final String fileName = resource.getFilename();
            final String url = resource.getURL().toString();
            // copy just resources from domibus-msh-test
            if (fileName != null && url.contains("domibus-msh-test")) {
                final File destinationPath = new File(destDirectory, fileName);
                Files.copy(resource.getInputStream(), destinationPath.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    public void deleteAllMessages(String... messageIds) {
        List<UserMessageLogDto> allMessages = new ArrayList<>();
        for (String messageId : messageIds) {
            if (StringUtils.isNotBlank(messageId)) {
                UserMessageLog byMessageId = userMessageLogDao.findByMessageId(messageId);
                if (byMessageId != null) {

                    UserMessageLogDto userMessageLogDto = new UserMessageLogDto(byMessageId.getUserMessage().getEntityId(), byMessageId.getUserMessage().getMessageId(), byMessageId.getBackend(), null);
                    userMessageLogDto.setProperties(userMessageDefaultServiceHelper.getProperties(byMessageId.getUserMessage()));
                    allMessages.add(userMessageLogDto);
                } else {
                    LOG.warn("MessageId [{}] not found", messageId);
                }
            }
        }
        if (allMessages.isEmpty()) {
            userMessageDefaultService.deleteMessages(allMessages);
        }
    }
}
