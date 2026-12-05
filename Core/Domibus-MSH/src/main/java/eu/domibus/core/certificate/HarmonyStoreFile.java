package eu.domibus.core.certificate;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.core.util.HarmonyFileWriter;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;

/**
 * The store and certificate files on the security volume: how they are read, how they are written,
 * and the store-format and password questions their consumers ask of them.
 *
 * <p>Every write goes through {@link HarmonyFileWriter} under the mode the service reads these
 * files with, so a peer sharing the volume always reads either the previous file or the complete
 * new one. Callers own their decisions and operator-facing lines, and every primitive answers
 * for a path, the one the resolved environment
 * or the property provider resolved for the store.
 */
public final class HarmonyStoreFile {

    private HarmonyStoreFile() {
    }

    /** A relative store location is read under the configuration location. */
    public static Path absolutePath(String configurationLocation, String location) {
        if (new File(location).isAbsolute()) {
            return Paths.get(location);
        }
        return Paths.get(configurationLocation, location);
    }

    public static boolean exists(Path path) {
        return Files.isRegularFile(path);
    }

    /** The store as it is on disk. */
    public static KeyStore open(Path path, String type, String description, String password) {
        try (InputStream content = Files.newInputStream(path)) {
            KeyStore keyStore = KeyStore.getInstance(type);
            keyStore.load(content, characters(password));
            return keyStore;
        } catch (IOException | GeneralSecurityException openFailure) {
            throw new DomibusCertificateException(
                    "Could not open the " + description + " at [" + path + "]", openFailure);
        }
    }

    /**
     * Whether the password opens the store, the question a per-start validation asks. False only
     * when the store rejected the password, which by both formats' password-derived integrity
     * check also covers content tampered after the write, since the two are indistinguishable.
     * Any other failure is the file's own fault, permissions or content, and propagates loudly:
     * answering it as a rejected password would send the operator to the wrong channel.
     */
    public static boolean opens(Path path, String type, String description, String password) {
        try {
            open(path, type, description, password);
            return true;
        } catch (DomibusCertificateException openFailure) {
            if (passwordRejected(openFailure)) {
                return false;
            }
            throw openFailure;
        }
    }

    /**
     * Whether an open failed on its password: the formats report a rejected password with this
     * cause and report nothing else with it, so a caller that opened once can tell the password
     * fault from the file's own without opening again.
     */
    public static boolean passwordRejected(Throwable failure) {
        for (Throwable cause = failure.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof UnrecoverableKeyException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the key entry under the alias opens with the key password. The alias is expected to be
     * in the store: an absent one is a different subject, decided before this is asked.
     */
    public static boolean keyEntryOpens(KeyStore keyStore, String alias, String keyEntryPassword) {
        try {
            return keyStore.getKey(alias, characters(keyEntryPassword)) != null;
        } catch (UnrecoverableKeyException keyRejected) {
            return false;
        } catch (GeneralSecurityException keyStoreFailure) {
            throw new DomibusCertificateException("Could not read the key [" + alias + "]", keyStoreFailure);
        }
    }

    /** An empty store of the declared format, to be filled and saved by the caller. */
    public static KeyStore emptyStore(String type, String description) {
        try {
            KeyStore keyStore = KeyStore.getInstance(type);
            keyStore.load(null, null);
            return keyStore;
        } catch (IOException | GeneralSecurityException storeFailure) {
            throw new DomibusCertificateException(
                    "Could not create a [" + type + "] store for the " + description, storeFailure);
        }
    }

    public static void putKeyEntry(KeyStore keyStore, String alias, KeyPair keyPair, X509Certificate certificate,
                                   String keyEntryPassword) {
        try {
            keyStore.setKeyEntry(alias, keyPair.getPrivate(), characters(keyEntryPassword),
                    new Certificate[]{certificate});
        } catch (GeneralSecurityException keyEntryFailure) {
            throw new DomibusCertificateException("Could not store the key [" + alias + "]", keyEntryFailure);
        }
    }

    public static void putTrustedCertificate(KeyStore keyStore, String alias, X509Certificate certificate) {
        try {
            keyStore.setCertificateEntry(alias, certificate);
        } catch (GeneralSecurityException certificateEntryFailure) {
            throw new DomibusCertificateException(
                    "Could not store the certificate [" + alias + "]", certificateEntryFailure);
        }
    }

    /** Whether any entry occupies the alias, of whatever kind. */
    public static boolean containsAlias(KeyStore keyStore, String alias) {
        try {
            return keyStore.containsAlias(alias);
        } catch (GeneralSecurityException lookupFailure) {
            throw new DomibusCertificateException("Could not look up the alias [" + alias + "]", lookupFailure);
        }
    }

    /** The certificate under the alias, or null when the store holds no such entry. */
    public static X509Certificate certificateOf(KeyStore keyStore, String alias) {
        try {
            Certificate certificate = keyStore.getCertificate(alias);
            return certificate instanceof X509Certificate x509Certificate ? x509Certificate : null;
        } catch (GeneralSecurityException lookupFailure) {
            throw new DomibusCertificateException("Could not read the certificate [" + alias + "]", lookupFailure);
        }
    }

    /**
     * Publishes a store at a path that holds nothing, the establishment writer: a name that is
     * taken refuses instead of being replaced, because the caller arbitrated over the absence it
     * observed and a file that appeared since is not its to overwrite.
     */
    public static void saveNew(Path path, String description, KeyStore keyStore, String password) {
        byte[] content = assemble(path, description, keyStore, password);
        try {
            HarmonyFileWriter.writeNew(path, content, HarmonyFileWriter.SERVICE_GROUP_READABLE);
        } catch (FileAlreadyExistsException taken) {
            throw new DomibusCertificateException("Refusing to create the " + description + " at [" + path
                    + "]: the name is already taken, and material that appeared outside this start is not"
                    + " overwritten.", taken);
        } catch (IOException writeFailure) {
            throw new DomibusCertificateException("Could not write [" + path + "]", writeFailure);
        }
    }

    private static byte[] assemble(Path path, String description, KeyStore keyStore, String password) {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try {
            keyStore.store(content, characters(password));
        } catch (IOException | GeneralSecurityException storeFailure) {
            throw new DomibusCertificateException(
                    "Could not assemble the " + description + " for [" + path + "]", storeFailure);
        }
        return content.toByteArray();
    }

    /** Publishes a certificate in its encoded form, the file a peer imports to trust this node. */
    public static void writeCertificate(Path certificateFile, X509Certificate certificate) {
        try {
            HarmonyFileWriter.writeAtomically(certificateFile, certificate.getEncoded(),
                    HarmonyFileWriter.SERVICE_GROUP_READABLE);
        } catch (GeneralSecurityException encodingFailure) {
            throw new DomibusCertificateException(
                    "Could not encode the certificate for [" + certificateFile + "]", encodingFailure);
        } catch (IOException writeFailure) {
            throw new DomibusCertificateException("Could not write [" + certificateFile + "]", writeFailure);
        }
    }

    /**
     * Whether a password stays inside printable ASCII, the alphabet every store format the
     * platform creates under accepts: two formats reject anything else outright, and a store of
     * the remaining one cannot move to the format the platform defaults to without being re-keyed
     * first. An absent password passes, since it is no password to judge.
     */
    public static boolean isPrintableAscii(String password) {
        return password == null || password.chars().allMatch(character -> character >= 0x20 && character <= 0x7E);
    }

    /** Added to a rejected-password refusal when the alphabet is the likely reason, and empty otherwise. */
    public static String nonAsciiHint(String password) {
        if (isPrintableAscii(password)) {
            return "";
        }
        return " The password carries characters outside printable ASCII, which the Java platform"
                + " rejects for PKCS12 and JCEKS stores.";
    }

    private static char[] characters(String password) {
        return password == null ? null : password.toCharArray();
    }
}
