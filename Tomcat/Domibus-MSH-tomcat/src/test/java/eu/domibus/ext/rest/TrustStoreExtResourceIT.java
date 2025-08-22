package eu.domibus.ext.rest;

import eu.domibus.api.crypto.SameResourceCryptoException;
import eu.domibus.ext.rest.util.LegacyRestUtil;
import eu.domibus.ext.rest.util.RestUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.DomibusHttpSessionStrategy;
import org.hamcrest.MatcherAssert;
import org.hamcrest.core.StringContains;
import org.junit.Assert;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Disabled;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

import java.io.InputStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author François Gautier
 * @since 5.0
 *
 * Pay attention with using gateway_truststore.jks because it will be overridden by 'uploadTruststore'
 */
@Disabled("Enable with EDELIVERY-15414")
public class TrustStoreExtResourceIT extends TrustStoreExtResourceBaseIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(TrustStoreExtResourceIT.class);

    public static final String TEST_ENDPOINT_RESOURCE = "/ext/truststore";
    public static final String TEST_ENDPOINT_DOWNLOAD = TEST_ENDPOINT_RESOURCE + "/download";
    public static final String TEST_ENDPOINT_ADD = TEST_ENDPOINT_RESOURCE + "/entries";
    public static final String TEST_ENDPOINT_ADD_WITH_SECURITY_PROFILES = TEST_ENDPOINT_RESOURCE + "/certificates";
    public static final String TEST_ENDPOINT_DELETE = TEST_ENDPOINT_RESOURCE + "/entries/{alias}";
    public static final String TEST_ENDPOINT_DELETE_WITH_SECURITY_PROFILES = TEST_ENDPOINT_RESOURCE + "/certificates/{partyName:.+}";

    @Autowired
    private TruststoreExtResource truststoreExtResource;

    @BeforeEach
    public void before() throws Exception {
        super.setUp(DomibusHttpSessionStrategy.SHARED_SESSION);
        restUtil = new RestUtil(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD, mockMvc);
        legacyRestUtil = new LegacyRestUtil(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD, mockMvc);
    }

    @Test
    public void uploadTrustStore() throws Exception {
        //given
        uploadTrustStore("keystores/default.jks", "default.jks", TEST_ENDPOINT_RESOURCE);

        //when
        MvcResult result = uploadTrustStore("keystores/gateway_truststore2.jks", "gateway_truststore2.jks", TEST_ENDPOINT_RESOURCE);

        //then
        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("\"Truststore file has been successfully replaced.\"", content);
    }

    @Test
    public void uploadTrustStoreMissingPassword() throws Exception {
        final String name = "keystores/default.jks";
        final String originalFilename = "default.jks";
        //given
        MvcResult result;
        KeyStore keystore;
        try (InputStream resourceAsStream = this.getClass().getClassLoader().getResourceAsStream(name)) {
            keystore = KeyStore.getInstance("jks");
            keystore.load(resourceAsStream, "test123".toCharArray());
        }
        LOG.info("upload truststore with aliases without password in the request [{}]", getAliases(keystore));

        try (InputStream resourceAsStream = this.getClass().getClassLoader().getResourceAsStream(name)) {
            MockMultipartFile multiPartFile = getMultiPartFile(originalFilename, resourceAsStream);

            result = mockMvc.perform(multipart(TEST_ENDPOINT_RESOURCE)
                            .file(multiPartFile)
                            .param("password", "")
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrf()))
                    .andExpect(status().is4xxClientError())
                    .andReturn();
        }

        //then
        String content = result.getResponse().getContentAsString();
        MatcherAssert.assertThat(content, StringContains.containsString("Failed to upload the truststoreFile file since its password was empty."));
    }

    @Test
    public void downloadTrustStore() throws Exception {
        //given
        uploadTrustStore("keystores/default.jks", "default.jks", TEST_ENDPOINT_RESOURCE);

        //when
        MvcResult result = downloadTrustStore(TEST_ENDPOINT_DOWNLOAD);

        // then
        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
    }

    @Test
    public void add() throws Exception {
        //given
        uploadTrustStore("keystores/gateway_truststore2.jks", "gateway_truststore2.jks", TEST_ENDPOINT_RESOURCE);

        //when
        MvcResult result = legacyRestUtil.addCertificateToStore(TEST_ENDPOINT_ADD);

        //then
        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("\"Certificate [red_gw] has been successfully added to the truststore.\"", content);
    }

    @Test
    public void addWithSecurityProfiles() throws Exception {
        //given
        uploadTrustStore("keystores/gateway_truststore2.jks", "gateway_truststore2.jks", TEST_ENDPOINT_RESOURCE);

        //when
        MvcResult result = restUtil.addCertificateToStore(TEST_ENDPOINT_ADD_WITH_SECURITY_PROFILES);

        //then
        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("\"Certificate [red_gw] has been successfully added to the truststore.\"", content);
    }

    @Test
    public void delete() throws Exception {
        //given
        uploadTrustStore("keystores/default.jks", "default.jks", TEST_ENDPOINT_RESOURCE);

        //when
        MvcResult result = legacyRestUtil.deleteCertificateFromStore(TEST_ENDPOINT_DELETE);

        //then
        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("\"Certificate [blue_gw] has been successfully removed from the truststore.\"", content);
    }

    @Test
    public void deleteWithSecurityProfiles() throws Exception {
        //given
        uploadTrustStore("keystores/default.jks", "default.jks", TEST_ENDPOINT_RESOURCE);

        try {
            restUtil.addCertificateToStore(TEST_ENDPOINT_ADD_WITH_SECURITY_PROFILES);
        } catch (SameResourceCryptoException e) {
            LOG.debug("Certificate already exists in truststore", e);
        }


        //when
        MvcResult result = restUtil.deleteCertificateFromStore(TEST_ENDPOINT_DELETE_WITH_SECURITY_PROFILES);

        //then
        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("\"Certificate [red_gw] has been successfully removed from the truststore.\"", content);
    }

    /**
     * Scenario when trying to add a certificate with a matching serial number and issuer as an existing certificate in the truststore.
     * @throws Exception
     */
    @Test
    public void addCertificateDupSerialNumber() throws Exception {
        //given
        uploadTrustStore("keystores/gateway_truststore_dupSerialNumber.jks", "gateway_truststore_dupSerialNumber.jks", TEST_ENDPOINT_RESOURCE);

        final String dupSNCertificate = "keystores/dupissuersn2_new_dupSerialNumber.cer";
        MvcResult result;

        try (InputStream resourceAsStream = this.getClass().getClassLoader().getResourceAsStream(dupSNCertificate)) {
            MockMultipartFile multiPartFile = getMultiPartFile(dupSNCertificate, resourceAsStream);

            result = mockMvc.perform(multipart(TEST_ENDPOINT_ADD)
                            .file(multiPartFile)
                            .param("alias", "dupissuersn2_new")
                            .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                            .with(csrf()))
                    .andExpect(status().is4xxClientError())
                    .andReturn();
        }

        String content = result.getResponse().getContentAsString();
        MatcherAssert.assertThat(content, StringContains.containsString("Duplicate Issuer and Serial Number found for certificates: dupissuersn2_new, dupissuersn2."));
    }
}
