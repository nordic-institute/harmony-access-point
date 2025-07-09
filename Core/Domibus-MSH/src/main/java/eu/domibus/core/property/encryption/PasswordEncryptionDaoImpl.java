package eu.domibus.core.property.encryption;

import eu.domibus.api.property.encryption.PasswordEncryptionSecret;
import eu.domibus.api.util.EncryptionUtil;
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

import javax.crypto.SecretKey;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static eu.domibus.api.property.encryption.PasswordEncryptionContextAbstract.ENCRYPTED_KEY;

/**
 * @author Cosmin Baciu
 * @since 4.1
 */
@Service
public class PasswordEncryptionDaoImpl implements PasswordEncryptionDao {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PasswordEncryptionDaoImpl.class);

    protected final EncryptionUtil encryptionUtil;

    public PasswordEncryptionDaoImpl(EncryptionUtil encryptionUtil) {
        this.encryptionUtil = encryptionUtil;
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = "encryptionKey", key = "#encryptedKeyLocation")
    @Override
    public PasswordEncryptionSecret getSecret(String encryptedKeyLocation) {
        LOG.debug("Getting the secret key from file [{}]", encryptedKeyLocation);
        String fileContent;
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        // TODO IB no leak here since the inputStream is closed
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

    @Override
    public PasswordEncryptionSecret createSecret(final String encryptedKeyLocation) {
        final SecretKey secretKey = encryptionUtil.generateSecretKey();
        final byte[] ivBytes = encryptionUtil.generateIV();
        final byte[] secretKeyBytes = secretKey.getEncoded();
        final int IVBytesLength = ivBytes.length;
        final byte[] secret = new byte[IVBytesLength + secretKeyBytes.length];
        System.arraycopy(ivBytes, 0, secret, 0, IVBytesLength);
        System.arraycopy(secretKeyBytes, 0, secret, IVBytesLength, secretKeyBytes.length);
        final String encodeBase64String = Base64.encodeBase64String(secret);
        final DomibusConfigurationManagerSpi domibusConfigurationProvider = DomibusConfigurationManagerSpiProvider.getConfigurationProvider();
        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(encodeBase64String.getBytes())) {
            // TODO IB no leak since try is used
            domibusConfigurationProvider.storeResource(new DomibusResource(ENCRYPTED_KEY, ENCRYPTED_KEY, encryptedKeyLocation, null, inputStream, null));
        } catch (IOException e) {
            throw new DomibusEncryptionException(String.format("Could not persist secret key into [%s]", encryptedKeyLocation));
        }

        final PasswordEncryptionSecret passwordEncryptionSecret = new PasswordEncryptionSecret();
        passwordEncryptionSecret.setInitVector(ivBytes);
        passwordEncryptionSecret.setSecretKey(secretKeyBytes);
        return passwordEncryptionSecret;
    }
}
