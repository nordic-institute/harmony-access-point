package eu.domibus.core.property.encryption;

import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.configuration.spi.DomibusConfigurationManagerSpi;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.core.util.DomibusEncryptionException;
import eu.domibus.core.util.EncryptionUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.IOUtils;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@Service
public class PasswordEncryptionDaoImpl implements PasswordEncryptionDao {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PasswordEncryptionDaoImpl.class);

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = "encryptionKey", key = "#encryptedKeyLocation")
    @Override
    public PasswordEncryptionSecret getSecret(String encryptedKeyLocation) {
        LOG.debug("Getting the secret key from file [{}]", encryptedKeyLocation);
        String fileContent;
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        DomibusResource resource = domibusConfigurationProvider.getResource(encryptedKeyLocation, "encryptedKey");

        try (InputStream inputStream = resource.getInputStream()){
            fileContent = IOUtils.toString(inputStream, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new DomibusEncryptionException(String.format("Could not read secret key from file [%s] ", encryptedKeyLocation), e);
        }
        final byte[] decodeBase64 = Base64.decodeBase64(fileContent);
        int ivBytesLength = EncryptionUtilImpl.INIT_VECTOR_LENGTH;
        final byte[] ivBytes = new byte[ivBytesLength];
        final int secretKeyLength = decodeBase64.length - ivBytesLength;
        final byte[] secretKeyBytes = new byte[secretKeyLength];

        LOG.debug("Copying initVector");
        System.arraycopy(decodeBase64, 0, ivBytes, 0, ivBytes.length);

        LOG.debug("Copying secretKey");
        System.arraycopy(decodeBase64, ivBytes.length, secretKeyBytes, 0, secretKeyLength);

        final PasswordEncryptionSecret passwordEncryptionSecret = new PasswordEncryptionSecret();
        passwordEncryptionSecret.setInitVector(ivBytes);
        passwordEncryptionSecret.setSecretKey(secretKeyBytes);
        return passwordEncryptionSecret;
    }

}
