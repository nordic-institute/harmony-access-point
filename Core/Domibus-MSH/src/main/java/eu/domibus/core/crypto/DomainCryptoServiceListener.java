package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;

import java.security.KeyStore;

public interface DomainCryptoServiceListener {

    void afterInit(Domain domain);

    void onValidateKeystore(Domain domain, KeyStore keystore);
}
