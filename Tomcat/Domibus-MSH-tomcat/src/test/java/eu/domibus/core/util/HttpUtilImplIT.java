package eu.domibus.core.util;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.util.HttpUtil;
import eu.domibus.ext.services.CacheExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.net.ssl.SSLHandshakeException;
import java.nio.charset.StandardCharsets;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

/**
 * @author Ionut Breaz
 * @since 5.2
 */
class HttpUtilImplIT extends AbstractTomcatTestIT {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HttpUtilImplIT.class);

    public static final String MOCKED_CLR_CONTENT = "Mocked CLR content";
    public static final String STORE_PASSWORD = "test123";
    public static final String WIRE_MOCK_BIND_ADDRESS = "localhost";

    @Autowired
    private CacheExtService cacheExtService;

    @Autowired
    HttpUtil httpUtil;

    @Test
    @Disabled
    void testDownloadFromATrustedHttpsServer() throws Exception {
        cacheExtService.evictCaches();
        // set up WireMock with a trusted TLS certificate
        WireMockServer wireMockServer = setupWireMock(true);

        try {
            // call the WireMock server using TLSGenericTruststore
            String mockedUrl = getMockedUrl(wireMockServer);
            String response = new String(httpUtil.downloadURL(mockedUrl).readAllBytes(), StandardCharsets.UTF_8);
            Assertions.assertEquals(MOCKED_CLR_CONTENT, response);
        } finally {
            wireMockServer.stop();
        }
    }

    @Test
    @Disabled
    void testDownloadFromAnUntrustedHttpsServer() {
        cacheExtService.evictCaches();
        // set up WireMock with his default TLS certificate that we do not trust
        WireMockServer wireMockServer = setupWireMock(false);

        try {
            // call the WireMock server using TLSGenericTruststore
            String mockedUrl = getMockedUrl(wireMockServer);
            SSLHandshakeException sslException = Assertions.assertThrows(SSLHandshakeException.class, () -> httpUtil.downloadURL(mockedUrl));
            LOG.info("SSL Exception: {}", sslException.toString());
            Assertions.assertTrue(sslException.getMessage().contains("PKIX path building failed"));
        } finally {
            wireMockServer.stop();
        }
    }

    @Test
    @Disabled
    void testDownloadFromATrustedHttpsServerButWithNoTLSKeystore() {
        cacheExtService.evictCaches();
        // set up WireMock with a trusted TLS certificate
        WireMockServer wireMockServer = setupWireMock(true);

        String tlsGenericTruststoreLocation = domibusPropertyProvider.getProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION);
        try {
            domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, "");
            String mockedUrl = getMockedUrl(wireMockServer);
            SSLHandshakeException sslException = Assertions.assertThrows(SSLHandshakeException.class, () -> httpUtil.downloadURL(mockedUrl));
            LOG.info("SSL exception: {}", sslException.toString());
            Assertions.assertTrue(sslException.getMessage().contains("PKIX path building failed"));
        } finally {
            domibusPropertyProvider.setProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TLS_GENERIC_TRUSTSTORE_LOCATION, tlsGenericTruststoreLocation);
            wireMockServer.stop();
        }
    }

    private String getMockedUrl(WireMockServer wireMockServer) {
        return "https://" + WIRE_MOCK_BIND_ADDRESS + ":" + wireMockServer.httpsPort();
    }

    private WireMockServer setupWireMock(boolean useTrustedTLSCertificate) {
        WireMockConfiguration wireMockConfiguration = WireMockConfiguration.wireMockConfig()
                .bindAddress(WIRE_MOCK_BIND_ADDRESS)
                .dynamicHttpsPort();

        // if we do not specify a keystore, WireMock will use a default TLS certificate
        if (useTrustedTLSCertificate) {
            String wireMockTLSKeystorePath = getClass().getClassLoader().getResource("keystores/wiremock_keystore.p12").getPath();
            wireMockConfiguration = wireMockConfiguration
                    .keystorePath(wireMockTLSKeystorePath)
                    .keystorePassword(STORE_PASSWORD)
                    .keyManagerPassword(STORE_PASSWORD);
        }

        WireMockServer wireMockServer = new WireMockServer(wireMockConfiguration);
        wireMockServer.start();
        LOG.info("WireMock is running. Port: [{}], isHttpsEnabled: [{}], baseUrl: [{}]", wireMockServer.httpsPort(), wireMockServer.isHttpsEnabled(), wireMockServer.baseUrl());

        WireMock.configureFor("https", WIRE_MOCK_BIND_ADDRESS, wireMockServer.httpsPort());

        wireMockServer.stubFor(WireMock.get(urlEqualTo("/"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody(MOCKED_CLR_CONTENT)));
        return wireMockServer;
    }
}
