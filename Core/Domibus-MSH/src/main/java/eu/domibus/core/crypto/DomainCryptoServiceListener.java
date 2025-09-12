package eu.domibus.core.crypto;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.ValidationIssue;

import java.security.KeyStore;
import java.util.List;

/**
 * @since 5.2
 * @author Cosmin Baciu
 */
public interface DomainCryptoServiceListener {

    void afterInit(Domain domain);

    List<ValidationIssue> onValidateKeystore(Domain domain, KeyStore keystore);
}
