package eu.domibus.core.property.tools;

import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile.KeyMaterial;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.util.EncryptionUtilImpl;
import eu.domibus.core.util.HarmonyCommandLine;
import org.apache.commons.codec.binary.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static eu.domibus.api.property.encryption.PasswordEncryptionContextAbstract.ENCRYPTED_KEY;
import static eu.domibus.core.property.tools.HarmonyOfflineConfigStore.DATABASE_URL;
import static eu.domibus.core.property.tools.HarmonyOfflineConfigStore.DATABASE_USER;
import static eu.domibus.core.property.encryption.PasswordEncryptionServiceImpl.ENC_END;
import static eu.domibus.core.property.encryption.PasswordEncryptionServiceImpl.ENC_START;

/**
 * Offline rotation of the property-encryption key, with every service and writer stopped.
 * The persisted side key precedes any row change and is published only after the row transaction
 * commits. A resumed run reuses that key and leaves rows already encrypted under it unchanged.
 * The service refuses to start while the side file remains.
 *
 * <p>The resolved environment supplies the key directory and the database password, including its
 * file companion. Plain JDBC keeps this maintenance operation independent of Spring and Envers.
 * Historical audit ciphertext stays under its original key, which backups must retain.
 */
public final class HarmonyEncryptionKeyRotation {

    static final int EXIT_OK = 0;
    static final int EXIT_ERROR = 1;
    private static final String KEY_DIR_VARIABLE = "HARMONY_ENCRYPTION_KEY_DIR";

    private HarmonyEncryptionKeyRotation() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String... args) {
        try {
            HarmonyProvenance.fromBootIndexes();
            HarmonyCommandLine commandLine = HarmonyCommandLine.parse(args, Set.of(DATABASE_URL, DATABASE_USER), Set.of());
            String url = commandLine.value(DATABASE_URL);
            String user = commandLine.value(DATABASE_USER);
            if (url == null || user == null) {
                throw new IllegalArgumentException(
                        "Usage: HarmonyEncryptionKeyRotation --db-url <url> --db-user <user>");
            }
            String keyDirectory = System.getenv(KEY_DIR_VARIABLE);
            if (keyDirectory == null || keyDirectory.isBlank()) {
                throw new IllegalArgumentException("The environment variable " + KEY_DIR_VARIABLE
                        + " must name the directory holding the live encryption key.");
            }
            Path liveKeyFile = Paths.get(keyDirectory, ENCRYPTED_KEY);
            if (!Files.exists(liveKeyFile)) {
                throw new IllegalStateException("No encryption key exists at [" + liveKeyFile
                        + "]: nothing to rotate. The key is created at service start.");
            }
            KeyMaterial oldKey = KeyMaterial.readFrom(liveKeyFile);
            Path sideFile = HarmonyEncryptionKeyFile.sideFile(liveKeyFile);
            int rekeyed;
            try (Connection connection = HarmonyOfflineConfigStore.open(commandLine)) {
                // A database we cannot reach must leave no pending-rotation mark.
                rekeyed = rekeyRows(connection, oldKey, sideFile);
            }
            HarmonyEncryptionKeyFile.publishRotationKey(sideFile, liveKeyFile);
            System.out.println("Harmony encryption key rotation complete: re-encrypted " + rekeyed
                    + " row(s). The new key is live at [" + liveKeyFile + "].");
            return EXIT_OK;
        } catch (SQLException | IOException | RuntimeException rotationFailure) {
            System.err.println("Harmony encryption key rotation failed: " + rotationFailure.getMessage());
            return EXIT_ERROR;
        }
    }

    /** Selects readable rows, settles the side key, computes rewrites and commits them together. */
    static int rekeyRows(Connection connection, KeyMaterial oldKey, Path sideFile) throws SQLException, IOException {
        EncryptionUtilImpl encryptionUtil = new EncryptionUtilImpl();
        List<Row> selected = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(
                     "SELECT DOMAIN_CODE, PROPERTY_NAME, PROPERTY_VALUE FROM HARMONY_AP_CONFIG")) {
            while (rows.next()) {
                String value = rows.getString(3);
                value = value == null ? "" : value.trim();
                if (HarmonyOfflineConfigStore.encrypted(value)) {
                    selected.add(new Row(rows.getString(1), rows.getString(2), value));
                }
            }
        }

        if (!Files.exists(sideFile)) {
            proveLiveKeyReads(encryptionUtil, selected, oldKey);
        }
        KeyMaterial newKey = HarmonyEncryptionKeyFile.settleRotationKey(sideFile);
        List<Row> rewrites = new ArrayList<>();
        for (Row row : selected) {
            String rewritten = rewriteUnderRotationKey(encryptionUtil, row, oldKey, newKey);
            if (rewritten != null) {
                rewrites.add(new Row(row.domainCode(), row.propertyName(), rewritten));
            }
        }

        return HarmonyOfflineConfigStore.write(connection,
                "UPDATE HARMONY_AP_CONFIG SET PROPERTY_VALUE = ? WHERE DOMAIN_CODE = ? AND PROPERTY_NAME = ?",
                update -> {
                    for (Row row : rewrites) {
                        update.setString(1, row.value());
                        update.setString(2, row.domainCode());
                        update.setString(3, row.propertyName());
                        update.executeUpdate();
                        System.out.println("  rekey [" + row.propertyName() + "] for domain [" + row.domainCode() + "].");
                    }
                    return rewrites.size();
                });
    }

    private static String decryptWithLiveKey(EncryptionUtilImpl encryptionUtil, byte[] cipherText, KeyMaterial oldKey) {
        try {
            return encryptionUtil.decrypt(cipherText, oldKey.key(), oldKey.spec());
        } catch (RuntimeException notUnderOldKey) {
            return null;
        }
    }

    private static void proveLiveKeyReads(EncryptionUtilImpl encryptionUtil, List<Row> rows, KeyMaterial oldKey) {
        for (Row row : rows) {
            byte[] cipherText = Base64.decodeBase64(
                    row.value().substring(ENC_START.length(), row.value().length() - ENC_END.length()));
            if (decryptWithLiveKey(encryptionUtil, cipherText, oldKey) == null) {
                throw new IllegalStateException("Row [" + row.propertyName() + "] for domain [" + row.domainCode()
                        + "] does not decrypt under the live key. No rotation key was created.");
            }
        }
    }

    private static String rewriteUnderRotationKey(EncryptionUtilImpl encryptionUtil, Row row,
                                                 KeyMaterial oldKey, KeyMaterial newKey) {
        byte[] cipherText = Base64.decodeBase64(
                row.value().substring(ENC_START.length(), row.value().length() - ENC_END.length()));
        String cleartext = decryptWithLiveKey(encryptionUtil, cipherText, oldKey);
        if (cleartext != null) {
            byte[] encrypted = encryptionUtil.encrypt(cleartext.getBytes(StandardCharsets.UTF_8),
                    newKey.key(), newKey.spec());
            return ENC_START + Base64.encodeBase64String(encrypted) + ENC_END;
        }
        // A resumed run may have committed these rows before publishing the side key.
        try {
            encryptionUtil.decrypt(cipherText, newKey.key(), newKey.spec());
            return null;
        } catch (RuntimeException notUnderNewKey) {
            throw new IllegalStateException("Row [" + row.propertyName() + "] for domain [" + row.domainCode()
                    + "] decrypts under neither the live key nor the rotation key. Restore the matching "
                    + "key file and re-run.");
        }
    }

    private record Row(String domainCode, String propertyName, String value) {
    }
}
