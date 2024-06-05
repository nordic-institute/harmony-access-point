package eu.domibus.api.pki;

import java.security.KeyStore;

/**
 * @author G. Maier
 * @since 5/29/24
 */
public class Pkcs11KeyStoreContentInfo extends KeyStoreContentInfo{
    private KeyStore keyStore;

    public KeyStore getKeyStore() {
        return keyStore;
    }

    public void setKeyStore(KeyStore keyStore) {
        this.keyStore = keyStore;
    }

    @Override
    public byte[] getContent() {
        throw new UnsupportedOperationException("The content of PKCS11 key stores is not accessible");
    }

    @Override
    public void setContent(byte[] content) {
        throw new UnsupportedOperationException("The content of PKCS11 key stores is not accessible");
    }

    @Override
    public KeyStore loadKeyStore() {
        return getKeyStore();
    }
}
