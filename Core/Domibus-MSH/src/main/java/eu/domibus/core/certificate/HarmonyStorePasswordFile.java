package eu.domibus.core.certificate;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.util.HarmonyFileWriter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The password files kept beside the stores they open: {@code <store>.password} holds a store's
 * own password and {@code <keystore>.key.password} the password of the private key entries
 * inside a keystore. Three readers share one layout: the TLS provisioning run, which also
 * writes the connector stores' files before the server starts, the TLS resource authority,
 * which serves the connector's credential from them, and the identity admission, which reads
 * a file an earlier install or the 2.x migration left beside an identity store once, as the
 * handover into the configuration store's row.
 *
 * <p>A write goes through {@link HarmonyFileWriter}, so a concurrent reader sees either the
 * previous password or the complete new one and never a partial file. It assumes nothing about
 * the directory: it creates only its own file, changes no ownership and no directory mode, which
 * is what lets it run both under the container's single writer and under the package's shared
 * security directory with its sticky bit.
 *
 * <p>A read strips exactly the trailing line terminators, the one exclusion the file medium
 * imposes on a password: a file restored by hand with a trailing newline still opens its store,
 * while a password ending in a space survives byte for byte. A file blank after that answers as
 * no password at all, so the readers fall through their chains instead of trying to open a store
 * with an empty password. A file that exists but cannot be read fails loudly: resolving it to no
 * password would present a missing-password boot refusal for what is really a permission fault.
 * Writes strip the same way, and refuse a blank password outright: a blank file could only
 * misdiagnose later.
 */
public final class HarmonyStorePasswordFile {

    private static final String STORE_PASSWORD_SUFFIX = ".password";

    private static final String KEY_ENTRY_PASSWORD_SUFFIX = ".key.password";

    private HarmonyStorePasswordFile() {
    }

    /** The password file of the store at the given location. */
    public static Path storePasswordFile(Path storeLocation) {
        return storeLocation.resolveSibling(storeLocation.getFileName() + STORE_PASSWORD_SUFFIX);
    }

    /** The password file of the private key entries inside the keystore at the given location. */
    public static Path keyEntryPasswordFile(Path keystoreLocation) {
        return keystoreLocation.resolveSibling(keystoreLocation.getFileName() + KEY_ENTRY_PASSWORD_SUFFIX);
    }

    public static boolean exists(Path passwordFile) {
        return Files.isRegularFile(passwordFile);
    }

    /** The password in the file, or null when the file holds nothing but line terminators. */
    public static String read(Path passwordFile) {
        try {
            String password = HarmonyEnvironmentSecret.stripTrailingLineTerminators(
                    Files.readString(passwordFile, StandardCharsets.UTF_8));
            return password.isEmpty() ? null : password;
        } catch (IOException readFailure) {
            throw new DomibusCertificateException(
                    "Could not read the password file [" + passwordFile + "]", readFailure);
        }
    }

    public static void write(Path passwordFile, String password) {
        String written = password == null ? "" : HarmonyEnvironmentSecret.stripTrailingLineTerminators(password);
        if (written.isEmpty()) {
            throw new DomibusCertificateException(
                    "Refusing to write a blank password to [" + passwordFile + "]: it would read back as no"
                            + " password at all.");
        }
        try {
            HarmonyFileWriter.writeAtomically(passwordFile, written.getBytes(StandardCharsets.UTF_8), HarmonyFileWriter.OWNER_ONLY);
        } catch (IOException writeFailure) {
            throw new DomibusCertificateException(
                    "Could not write the password file [" + passwordFile + "]", writeFailure);
        }
    }

}
