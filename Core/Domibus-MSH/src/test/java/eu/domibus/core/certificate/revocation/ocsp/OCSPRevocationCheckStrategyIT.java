package eu.domibus.core.certificate.revocation.ocsp;

import eu.domibus.SpringTestConfiguration;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.util.ClassUtil;
import eu.domibus.api.util.HttpUtil;
import eu.domibus.core.cache.DomibusCacheConfiguration;
import eu.domibus.core.certificate.CertificateHelper;
import eu.domibus.core.certificate.revocation.AbstractCertificateRevocationCheckStrategy;
import eu.domibus.core.crypto.TLSGenericCertificateManagerImpl;
import eu.domibus.core.property.DomibusPropertyProviderImpl;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.GlobalPropertyMetadataManager;
import eu.domibus.core.property.GlobalPropertyMetadataManagerImpl;
import eu.domibus.core.property.NestedPropertiesManager;
import eu.domibus.core.property.PrimitivePropertyTypesManager;
import eu.domibus.core.property.PropertyChangeManager;
import eu.domibus.core.property.PropertyProviderDispatcher;
import eu.domibus.core.property.PropertyProviderHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.test.common.PKIUtil;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.support.NoOpCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.Security;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.List;

import static eu.domibus.api.cache.DomibusLocalCacheService.OCSP_BY_CERT;
import static eu.domibus.common.DomibusCacheConstants.CACHE_MANAGER;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/**
 * Integration test for {@code OCSPRevocationCheckStrategy} class
 * The ocsp_response* files were generated in HttpUtilImpl#getByteArrayInputStream by copying the response.entity.content
 * from a local openssl responder for each of the certificates
 *
 * @author G. Maier
 * @since 5.2
 */
@ExtendWith(SpringExtension.class)
public class OCSPRevocationCheckStrategyIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(OCSPRevocationCheckStrategyIT.class);
    protected static final String RESOURCE_FILEPATH = "eu/domibus/core/security/certificate/revocation/ocsp/";

    private static X509Certificate certificateNotRevoked;
    private static X509Certificate certificateRevoked;
    private static KeyStore keyStoreWithIssuerCertificate;

    @BeforeAll
    public static void setUpConstants() throws Exception {
        PKIUtil pkiUtil = new PKIUtil();
        Security.addProvider(new org.bouncycastle.jce.provider.BouncyCastleProvider());

        certificateNotRevoked = pkiUtil.loadCertificate(RESOURCE_FILEPATH + "cert_not_revoked.crt");
        certificateRevoked = pkiUtil.loadCertificate(RESOURCE_FILEPATH + "cert_revoked.crt");
        keyStoreWithIssuerCertificate = pkiUtil.loadKeyStore(RESOURCE_FILEPATH + "tls_generic_truststore.jks", "test123".toCharArray());
    }

    @Configuration
    @EnableCaching
    @Import({DomibusCacheConfiguration.class, SpringTestConfiguration.class})
    static class SpringConfig {
        @Bean
        public AbstractCertificateRevocationCheckStrategy ocspCheckStrategy() {
            TLSGenericCertificateManagerImpl genericCertificateManager = mock(TLSGenericCertificateManagerImpl.class);
            doReturn(keyStoreWithIssuerCertificate).when(genericCertificateManager).getTLSGenericTruststore();
            DomibusPropertyProviderImpl propertyProvider = mock(DomibusPropertyProviderImpl.class);
            doReturn(true).when(propertyProvider).getBooleanProperty(anyString());
            return new OCSPRevocationCheckStrategy(getOcspUtil(), genericCertificateManager, propertyProvider);
        }

        @Bean
        public OCSPUtil getOcspUtil() {
            return new OCSPUtil(getHttpUtil());
        }

        @Bean(name = CACHE_MANAGER)
        public CacheManager getCacheManger() {
            return mock(CacheManager.class);
        }

        @Bean
        @Primary
        public HttpUtil getHttpUtil() {
            return mock(HttpUtil.class);
        }

        @Bean
        public GlobalPropertyMetadataManager domibusPropertyMetadataManager() {
            return mock(GlobalPropertyMetadataManagerImpl.class);
        }

        @Bean
        public List<DomibusPropertyMetadataManagerSPI> propertyMetadataManagers() {
            return Arrays.asList(mock(DomibusPropertyMetadataManagerSPI.class));
        }

        @Bean
        public PropertyProviderDispatcher domibusPropertyProviderDispatcher() {
            return mock(PropertyProviderDispatcher.class);
        }

        @Bean
        public ClassUtil classUtil() {
            return mock(ClassUtil.class);
        }

        @Bean
        public PropertyChangeManager domibusPropertyChangeManager() {
            return mock(PropertyChangeManager.class);
        }

        @Bean
        public PrimitivePropertyTypesManager primitivePropertyTypesManager() {
            return mock(PrimitivePropertyTypesManager.class);
        }

        @Bean
        public NestedPropertiesManager domibusNestedPropertiesManager() {
            return mock(NestedPropertiesManager.class);
        }

        @Bean
        public PropertyProviderHelper domibusPropertyProviderHelper() {
            return mock(PropertyProviderHelper.class);
        }

        @Bean
        public DomibusRawPropertyProvider domibusRawPropertyProvider() {
            return mock(DomibusRawPropertyProvider.class);
        }

        @Bean
        public CertificateHelper certificateHelper(){
            return mock(CertificateHelper.class);
        }

        @Primary
        @Bean
        public CacheManager cacheManager() {
            return mock(CacheManager.class);
        }
    }

    @Autowired
    private AbstractCertificateRevocationCheckStrategy ocspCheckStrategy;

    @Autowired
    private HttpUtil httpUtilMock;

    @Autowired
    private CacheManager cacheManagerMock;

    @BeforeEach
    public void prepareTest() {
        reset(cacheManagerMock);
        doReturn(new NoOpCache(OCSP_BY_CERT)).when(cacheManagerMock).getCache(OCSP_BY_CERT);
    }

    @Test
    void testIsCertificateRevokedWhenCertificateIsNotRevoked() throws IOException, NoSuchAlgorithmException, KeyManagementException {
        URL resource = Thread.currentThread().getContextClassLoader().getResource(RESOURCE_FILEPATH + "ocsp_response_not_revoked");
        ByteArrayInputStream preparedResponse = new ByteArrayInputStream(FileUtils.readFileToByteArray(new File(resource.getPath())));
        doReturn(preparedResponse).when(httpUtilMock).postBytes(anyString(), anyList(), any(byte[].class));

        boolean revoked = ocspCheckStrategy.isCertificateRevoked(certificateNotRevoked);
        assertFalse(revoked, "Method should return false for revoked certificate");
        verify(cacheManagerMock).getCache(OCSP_BY_CERT);
    }

    @Test
    void testIsCertificateRevokedWhenCertificateIsRevoked() throws IOException, NoSuchAlgorithmException, KeyManagementException {
        URL resource = Thread.currentThread().getContextClassLoader().getResource(RESOURCE_FILEPATH + "ocsp_response_revoked");
        ByteArrayInputStream preparedResponse = new ByteArrayInputStream(FileUtils.readFileToByteArray(new File(resource.getPath())));
        doReturn(preparedResponse).when(httpUtilMock).postBytes(anyString(), anyList(), any(byte[].class));

        boolean revoked = ocspCheckStrategy.isCertificateRevoked(certificateRevoked);
        assertTrue(revoked, "Method should return false for revoked certificate");
        verify(cacheManagerMock).getCache(OCSP_BY_CERT);
    }
}
