package eu.domibus.core.encryption;

import eu.domibus.api.encryption.EncryptionService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.payload.encryption.PayloadEncryptionService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PAYLOAD_ENCRYPTION_ACTIVE;

@Service
public class EncryptionServiceImpl implements EncryptionService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(EncryptionServiceImpl.class);

    protected PayloadEncryptionService payloadEncryptionService;

    protected PasswordEncryptionService passwordEncryptionService;

    protected DomibusPropertyProvider domibusPropertyProvider;

    protected DomainService domainService;

    protected DomainContextProvider domainContextProvider;

    protected EncryptionServiceImpl() {
    }

    @Autowired
    public EncryptionServiceImpl(
            PayloadEncryptionService payloadEncryptionService,
            PasswordEncryptionService passwordEncryptionService,
            DomibusPropertyProvider domibusPropertyProvider,
            DomainService domainService,
            DomainContextProvider domainContextProvider) {
        this.payloadEncryptionService = payloadEncryptionService;
        this.passwordEncryptionService = passwordEncryptionService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainService = domainService;
        this.domainContextProvider = domainContextProvider;
    }

    @Override
    public void initEncryption() {
        final boolean anyEncryptionActive = isAnyEncryptionActive();
        if (!anyEncryptionActive) {
            LOG.info("Encryption is not active; exiting");
            return;
        }

        doHandleEncryption();
    }

    protected void doHandleEncryption() {
        LOG.info("Handling encryption");

        try {
            payloadEncryptionService.createPayloadEncryptionKeyForAllDomainsIfNotExists();
        } catch (Exception e) {
            LOG.error("Error creating payload encryption key", e);
        }

        try {
            passwordEncryptionService.encryptPasswords();
        } catch (Exception e) {
            // the one failure of password encryption the start may not log and carry on from: a
            // custody failure of the property-encryption key leaves the node without a key it can
            // decrypt with, so it reaches the context boundary and stops it
            if (HarmonyEncryptionKeyException.isPresentIn(e)) {
                throw new HarmonyEncryptionKeyException("The property-encryption key could not be settled"
                        + " while encrypting the configured passwords", e);
            }
            LOG.error("Error encrypting passwords", e);
        }

        LOG.info("Finished handling encryption");
    }

    protected boolean isAnyEncryptionActive() {
        final boolean generalPasswordEncryptionActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
        if (generalPasswordEncryptionActive) {
            LOG.debug("General password encryption is active");
            return true;
        }

        final List<Domain> domains = domainService.getDomains();
        for (Domain domain : domains) {
            final Boolean payloadEncryptionActive = domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_PAYLOAD_ENCRYPTION_ACTIVE);
            if (BooleanUtils.isTrue(payloadEncryptionActive)) {
                LOG.debug("Payload encryption is active for domain [{}]", domain);
                return true;
            }

            final boolean passwordEncryptionActive = domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
            if (passwordEncryptionActive) {
                LOG.debug("Password encryption is active for domain [{}]", domain);
                return true;
            }
        }

        return false;
    }

}
