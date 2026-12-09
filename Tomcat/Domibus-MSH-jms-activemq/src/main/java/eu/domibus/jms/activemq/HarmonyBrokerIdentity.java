package eu.domibus.jms.activemq;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_TLS_KEY_STORE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_TLS_KEY_STORE_PASSWORD;

/**
 * The client identity the Access Point presents to the message broker.
 * The identity is loaded here, never selected. Which certificate a connection presents
 * belongs to the handshake negotiation. Both broker channels, the messaging connection and
 * the management channel, present the same identity, so a change here reaches both.
 */
record HarmonyBrokerIdentity(KeyManager[] managers, String description) {

    static HarmonyBrokerIdentity none() {
        return new HarmonyBrokerIdentity(null, "");
    }

    static HarmonyBrokerIdentity load(String path, String password) throws GeneralSecurityException {
        boolean hasPath = path != null && !path.isBlank();
        boolean hasPassword = password != null && !password.isEmpty();
        if (hasPath != hasPassword) {
            throw new IllegalArgumentException("The message broker identity needs both " + ACTIVE_MQ_TLS_KEY_STORE
                    + " and " + ACTIVE_MQ_TLS_KEY_STORE_PASSWORD + ", found only "
                    + (hasPath ? ACTIVE_MQ_TLS_KEY_STORE : ACTIVE_MQ_TLS_KEY_STORE_PASSWORD));
        }
        if (!hasPath) {
            return none();
        }
        KeyStore store = KeyStore.getInstance("PKCS12");
        KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        try (InputStream input = Files.newInputStream(Path.of(path))) {
            try {
                store.load(input, password.toCharArray());
                factory.init(store, password.toCharArray());
            } catch (IOException | GeneralSecurityException e) {
                throw new IllegalArgumentException("The message broker identity file '" + path
                        + "' could not be opened with the configured password: " + e.getMessage(), e);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("The message broker identity file '" + path
                    + "' cannot be read: " + e.getMessage(), e);
        }
        List<String> descriptions = new ArrayList<>();
        for (String alias : Collections.list(store.aliases())) {
            if (store.entryInstanceOf(alias, KeyStore.PrivateKeyEntry.class)) {
                X509Certificate certificate = (X509Certificate) store.getCertificate(alias);
                descriptions.add("(" + certificate.getSubjectX500Principal().getName() + ", expires "
                        + certificate.getNotAfter().toInstant().atZone(ZoneOffset.UTC).toLocalDate() + ")");
            }
        }
        if (descriptions.isEmpty()) {
            throw new IllegalArgumentException("The message broker identity file '" + path + "' holds no private key");
        }
        return new HarmonyBrokerIdentity(factory.getKeyManagers(), ", identity file " + path + " loaded with " + descriptions.size()
                + (descriptions.size() == 1 ? " private key entry " : " private key entries ")
                + String.join(", ", descriptions));
    }

    boolean present() {
        return managers != null;
    }
}
