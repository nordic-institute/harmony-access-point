package eu.domibus.api.pki;

import java.io.IOException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;

/**
 * @author G. Maier
 * @since 5.2
 */
public class KeyStoreUtils {
    public static KeyStore getNewKeystore(String type) throws KeyStoreException, CertificateException, IOException, NoSuchAlgorithmException {
        KeyStore instance = KeyStore.getInstance(type);
        instance.load(null, null);
        return instance;
    }
}
