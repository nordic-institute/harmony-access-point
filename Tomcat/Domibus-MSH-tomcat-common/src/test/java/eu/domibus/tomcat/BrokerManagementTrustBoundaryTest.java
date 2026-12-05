package eu.domibus.tomcat;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import eu.domibus.api.crypto.TLSGenericCertificateManager;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.crypto.TLSGenericTrustManager;
import eu.domibus.core.crypto.TLSMshTrustStorePersistenceInfoImpl;
import eu.domibus.core.util.TLSMshTrustManager;
import eu.domibus.jms.activemq.HarmonyBrokerManagementTls;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrokerManagementTrustBoundaryTest {
    private static final String STORE_PASSWORD = "test123";
    private static final String FIXTURE = "keystores/wiremock_keystore.jks";

    @RegisterExtension
    static WireMockExtension server = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().dynamicHttpsPort()
                    .keystorePath(BrokerManagementTrustBoundaryTest.class.getClassLoader().getResource(FIXTURE).getPath())
                    .keystorePassword(STORE_PASSWORD).keyManagerPassword(STORE_PASSWORD))
            .build();

    @Mock
    DomibusPropertyProvider properties;
    @Mock
    CertificateService certificateService;
    @Mock
    TLSMshTrustStorePersistenceInfoImpl persistence;
    @Mock
    DomibusConfigurationService configuration;
    @Mock
    DomainContextProvider domains;
    @Mock
    TLSGenericCertificateManager genericCertificates;
    @TempDir
    Path temporary;

    private SSLContext previousDefault;
    private X509Certificate[] chain;
    private Path identity;
    private Path ca;

    @BeforeEach
    void captureDefaultAndDeriveMaterial() throws Exception {
        previousDefault = SSLContext.getDefault();
        KeyStore fixture = KeyStore.getInstance("JKS");
        try (var input = getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            fixture.load(input, STORE_PASSWORD.toCharArray());
        }
        chain = new X509Certificate[]{(X509Certificate) fixture.getCertificate("wiremock")};
        ca = temporary.resolve("management-ca.pem");
        Files.writeString(ca, "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(chain[0].getEncoded())
                + "\n-----END CERTIFICATE-----\n", StandardCharsets.US_ASCII);
        KeyStore converted = KeyStore.getInstance("PKCS12");
        converted.load(null);
        converted.setKeyEntry("wiremock", fixture.getKey("wiremock", STORE_PASSWORD.toCharArray()),
                STORE_PASSWORD.toCharArray(), chain);
        identity = temporary.resolve("identity.p12");
        try (var output = Files.newOutputStream(identity)) {
            converted.store(output, STORE_PASSWORD.toCharArray());
        }
    }

    @AfterEach
    void restoreDefault() {
        SSLContext.setDefault(previousDefault);
    }

    @Test
    void theCoreManagersRejectTheManagementCaTheInstalledContextTrusts() throws Exception {
        assertThrows(SSLHandshakeException.class, this::peer);
        install();
        assertEquals(chain[0].getSubjectX500Principal().getName(), peer());
        when(properties.getBooleanProperty(DOMIBUS_SECURITY_TLS_USE_CACERTS)).thenReturn(true);
        when(properties.getBooleanProperty(DOMIBUS_SECURITY_TLS_GENERIC_USE_CACERTS)).thenReturn(true);
        when(persistence.getFileLocation()).thenReturn("");
        when(genericCertificates.getTLSGenericTruststore()).thenReturn(null);
        TLSMshTrustManager msh = mshManager();
        TLSGenericTrustManager generic = new TLSGenericTrustManager(genericCertificates, properties);
        assertThrows(CertificateException.class, () -> msh.checkServerTrusted(chain, "RSA"));
        assertThrows(CertificateException.class, () -> generic.checkServerTrusted(chain, "RSA"));
    }

    @Test
    void theCoreManagersAcceptThroughTheirOwnTruststore() throws Exception {
        KeyStore own = KeyStore.getInstance(KeyStore.getDefaultType());
        own.load(null);
        own.setCertificateEntry("wiremock", chain[0]);
        when(persistence.getFileLocation()).thenReturn("own-truststore");
        when(certificateService.getStore(persistence)).thenReturn(own);
        when(genericCertificates.getTLSGenericTruststore()).thenReturn(own);
        TLSMshTrustManager msh = mshManager();
        TLSGenericTrustManager generic = new TLSGenericTrustManager(genericCertificates, properties);
        assertDoesNotThrow(() -> msh.checkServerTrusted(chain, "RSA"));
        assertDoesNotThrow(() -> generic.checkServerTrusted(chain, "RSA"));
    }

    @Test
    void thePlatformAnchorsAreUnchangedByTheInstall() throws Exception {
        Set<String> before = platformAnchors();
        install();
        assertEquals(before, platformAnchors());
    }

    private void install() {
        when(properties.getProperty(ACTIVE_MQ_JMX_TLS_MODE)).thenReturn("mutual");
        when(properties.getProperty(ACTIVE_MQ_JMX_USER)).thenReturn("harmony-ap");
        when(properties.getProperty(ACTIVE_MQ_JMX_PASSWORD)).thenReturn("jmx-test-password");
        when(properties.getCommaSeparatedPropertyValues(ACTIVE_MQ_JMXURL))
                .thenReturn(List.of("service:jmx:rmi:///jndi/rmi://broker.example:1199/jmxrmi"));
        when(properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE)).thenReturn(identity.toString());
        when(properties.getProperty(ACTIVE_MQ_TLS_KEY_STORE_PASSWORD)).thenReturn(STORE_PASSWORD);
        when(properties.getProperty(ACTIVE_MQ_JMX_TLS_CA_FILE)).thenReturn(ca.toString());
        new HarmonyBrokerManagementTls(properties).initialise();
    }

    private TLSMshTrustManager mshManager() {
        return new TLSMshTrustManager(properties, certificateService, persistence, configuration, domains);
    }

    private String peer() throws Exception {
        try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault()
                .createSocket(InetAddress.getLoopbackAddress(), server.getRuntimeInfo().getHttpsPort())) {
            socket.setSoTimeout(10_000);
            socket.startHandshake();
            return socket.getSession().getPeerPrincipal().getName();
        }
    }

    private static Set<String> platformAnchors() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        Set<String> result = new HashSet<>();
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509TrustManager trust) {
                for (Certificate certificate : trust.getAcceptedIssuers()) {
                    result.add(Base64.getEncoder().encodeToString(certificate.getEncoded()));
                }
            }
        }
        return result;
    }
}
