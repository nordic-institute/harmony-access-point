package eu.domibus.plugin.ws.property;

import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.core.converter.DomibusCoreMapper;
import eu.domibus.core.property.decryption.plugin.PasswordDecryptionExtServiceImpl;
import eu.domibus.core.property.encryption.plugin.PasswordEncryptionExtServiceImpl;
import eu.domibus.ext.domain.DomainDTO;
import eu.domibus.ext.services.PasswordDecryptionExtService;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.plugin.ws.AbstractWSPluginTestIT;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.apache.commons.lang3.StringUtils.isNoneBlank;

public class PasswordDecryptionExtServiceIT extends AbstractWSPluginTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PasswordDecryptionExtServiceIT.class);

    @Autowired
    private WSPluginPropertyManager wsPluginPropertyManager;

    @Autowired
    private PasswordDecryptionExtService passwordDecryptionExtService;

    @Autowired
    private PasswordDecryptionExtServiceImpl pwdDecryptionServiceImpl;

    @Autowired
    private DomainContextProvider domainContextProvider;

    @Autowired
    private DomibusCoreMapper coreMapper;

    @Test
    public void decryptProperty() {
        String username = wsPluginPropertyManager.getKnownPropertyValue(WSPluginPropertyManager.DISPATCHER_PUSH_AUTH_USERNAME);
        String password = wsPluginPropertyManager.getKnownPropertyValue(WSPluginPropertyManager.DISPATCHER_PUSH_AUTH_PASSWORD);
        final DomainDTO domain = coreMapper.domainToDomainDTO(domainContextProvider.getCurrentDomainSafely());
        LOG.debug("Decrypting wsplugin.push.auth property password [{}] for domain [{}]", password, domain);
        String decryptedPassword = "";
        if (isNoneBlank(username, password)) {
            decryptedPassword = passwordDecryptionExtService.decryptProperty(domain, username, password);
        }
        Assertions.assertNotEquals(decryptedPassword, password);
    }

    @Test
    public void isValueEncryptedNonEncrypted() {
        boolean isValueEncrypted = passwordDecryptionExtService.isValueEncrypted("nonEncrypted");
        Assertions.assertFalse(isValueEncrypted);
    }

    @Test
    public void isValueEncryptedBlank() {
        boolean isValueEncrypted = passwordDecryptionExtService.isValueEncrypted("");
        Assertions.assertFalse(isValueEncrypted);
    }

}

