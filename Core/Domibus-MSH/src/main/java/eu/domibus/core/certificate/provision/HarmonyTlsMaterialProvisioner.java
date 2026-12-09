package eu.domibus.core.certificate.provision;

import eu.domibus.api.pki.DomibusCertificateException;
import eu.domibus.core.certificate.HarmonyStoreFile;
import eu.domibus.core.certificate.HarmonyStorePasswordFile;
import eu.domibus.core.certificate.provision.HarmonyCertificateGenerator.CertificateProfile;
import eu.domibus.core.certificate.provision.HarmonyProvisionRefusal.Reason;
import eu.domibus.core.certificate.provision.HarmonyTlsMaterialConfiguration.Material;
import eu.domibus.core.certificate.provision.HarmonyTlsMaterialConfiguration.Store;
import eu.domibus.core.util.HarmonyCommandLine;
import eu.domibus.core.util.HarmonyFileWriter;
import eu.domibus.core.util.HarmonyPasswordGenerator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;
import java.util.Set;


/**
 * Prepares the TLS material the node's endpoint presents before the server starts: the keystore
 * the connector opens and the truststore beside it. Runs once per start, from the platform's own
 * boot sequence under the shared-volume generation lock, over the resolved environment, with no
 * Spring context and nothing of the application started yet. The AS4 identity stores are not its
 * subject: the application admits them itself at its start.
 *
 * <p>Two passes, and the order is the contract. The first pass only assesses: it reads what is at
 * each store's location and which password is selected for it, and checks that every store already
 * there opens under that password and that every store about to be created can be created under
 * its own. Any of those can refuse, and a refusal stops the start having written nothing, so the
 * volume is exactly as the operator left it and their remediation is the only thing that changes
 * it. Only when nothing refuses does the second pass write: a generated password before the store
 * it opens, the store before the certificate exported from it, so an interruption anywhere leaves
 * a state a re-run completes or leaves alone.
 *
 * <p>A location says nothing about who placed the material or whether any was ever there. A store
 * found at its location is opened and validated, whoever put it there. A location holding nothing
 * receives a generated store, at the default location or at one the operator declared, and the
 * start says so when the location was declared. Nothing distinguishes a first start from material
 * lost later, so nothing here claims to: a generated store is new material, and restoring the old
 * one from a backup remains the operator's when it is needed.
 *
 * <p>What exists is never mutated. An existing truststore keeps its entries whatever they are, an
 * existing keystore is never exported from, and an export left by an earlier generation is neither
 * read nor compared nor rewritten. The certificate is exported once, by the generation that
 * produced it.
 *
 * <p>The certificate subject and its alternative name arrive as arguments rather than through the
 * environment, for the reason {@link HarmonyTlsMaterialConfiguration} gives.
 */
public final class HarmonyTlsMaterialProvisioner {

    static final int EXIT_OK = 0;

    static final int EXIT_FAILED = 1;

    static final String TLS_DISTINGUISHED_NAME = "--tls-dn";

    static final String TLS_SUBJECT_ALTERNATIVE_NAME = "--tls-san";

    private final HarmonyTlsMaterialConfiguration configuration;

    HarmonyTlsMaterialProvisioner(HarmonyTlsMaterialConfiguration configuration) {
        this.configuration = configuration;
    }

    public static void main(String[] args) {
        System.exit(run(args, System.getenv()));
    }

    static int run(String[] args, Map<String, String> environment) {
        HarmonyCommandLine commandLine;
        try {
            commandLine = HarmonyCommandLine.parse(args,
                    Set.of(TLS_DISTINGUISHED_NAME, TLS_SUBJECT_ALTERNATIVE_NAME), Set.of());
        } catch (IllegalArgumentException refusedArguments) {
            System.err.println("TLS material provisioning failed: " + refusedArguments.getMessage());
            return EXIT_FAILED;
        }
        try {
            new HarmonyTlsMaterialProvisioner(
                    new HarmonyTlsMaterialConfiguration(environment, commandLine.value(TLS_DISTINGUISHED_NAME),
                            commandLine.value(TLS_SUBJECT_ALTERNATIVE_NAME))).provision();
        } catch (HarmonyProvisionRefusal refusal) {
            System.err.println(refusal.getMessage());
            return EXIT_FAILED;
        } catch (RuntimeException failure) {
            System.err.println("TLS material provisioning failed: " + failure.getMessage());
            failure.printStackTrace();
            return EXIT_FAILED;
        }
        return EXIT_OK;
    }

    void provision() {
        Material tls = configuration.material();
        StoreState keystore = inspect(tls.keystore());
        StoreState truststore = inspect(tls.truststore());
        assess(tls, keystore, truststore);
        prepare(tls, keystore, truststore);
        noticeUnusedPasswordFiles(tls);
    }

    private void assess(Material tls, StoreState keystore, StoreState truststore) {
        requireSubjectWhenGenerating(tls, keystore);
        requireNewStorePasswords(tls, keystore, truststore);
        requireExistingStoresOpen(keystore, truststore);
    }

    // --- What this start finds, read once ------------------------------------------------------

    /**
     * One store as this start found it: whether a store file is at its location, and the password
     * selected for it. Both are read once, here, so the assessment and the writes that follow
     * answer for the same facts and no sentence about them comes from a second read.
     */
    private record StoreState(Store store, boolean present, Credential credential) {
    }

    /**
     * The password selected for a store and where it came from. A supplied value, through the
     * variable or its file companion, is the password whatever it holds, the empty string included,
     * and the password file beside the store is then not read. Only with nothing supplied does that
     * file count, and a file that is there but holds nothing is a fact of its own: not a missing
     * password, an empty one, which is never replaced and never opens anything.
     */
    private record Credential(String password, Source source, Path passwordFile) {

        enum Source {
            SUPPLIED,
            FILE,
            FILE_EMPTY,
            ABSENT
        }

        boolean empty() {
            return source == Source.FILE_EMPTY || (password != null && password.isEmpty());
        }

        /** Which channel fed the password: an operator cannot fix what they cannot locate. */
        String chain(String description) {
            return switch (source) {
                case SUPPLIED -> String.format("The %s password came from the operator environment.", description);
                case FILE -> String.format("The %s password came from the password file '%s'.", description, passwordFile);
                case FILE_EMPTY -> String.format("The %s password file '%s' exists but is empty, so no password"
                        + " is read from it.", description, passwordFile);
                case ABSENT -> String.format("No %s password is available: no operator value is set and the password"
                        + " file '%s' does not exist.", description, passwordFile);
            };
        }
    }

    private static StoreState inspect(Store store) {
        return new StoreState(store, storeFilePresent(store), selectPassword(store));
    }

    /**
     * Whether a store file is at the location, so it is opened and validated, or the location holds
     * nothing, so a store is generated there. A name occupied by anything else refuses: a directory,
     * a link whose target is gone, a special file. Generating over it would write into something the
     * platform did not put there, and opening it would fail for a reason that is not the password's.
     * The answer never follows a final link, so a usable link to a store file is a present store and a
     * dangling one is an occupied name. A name that cannot be inspected refuses too, instead of
     * reading as free.
     */
    private static boolean storeFilePresent(Store store) {
        if (Files.isRegularFile(store.path())) {
            return true;
        }
        try {
            if (!HarmonyFileWriter.destinationTaken(store.path())) {
                return false;
            }
        } catch (IOException inspectionFailure) {
            throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                    "The " + store.description() + " location [" + store.path() + "] cannot be inspected [cause="
                            + inspectionFailure + "]. Nothing is generated over a name the platform cannot read:"
                            + " fix the path's permissions, or restore the store from your security-directory backup.");
        }
        throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                "The " + store.description() + " location [" + store.path() + "] is occupied by something that is"
                        + " not a store file: a directory, a link whose target is gone, or a special file. Nothing is"
                        + " generated over it: place the store file there, or remove what occupies the name to have"
                        + " a store generated.");
    }

    private static Credential selectPassword(Store store) {
        Path passwordFile = storePasswordFile(store);
        if (store.suppliedPassword() != null) {
            return new Credential(store.suppliedPassword(), Credential.Source.SUPPLIED, passwordFile);
        }
        if (!Files.isRegularFile(passwordFile)) {
            try {
                if (!HarmonyFileWriter.destinationTaken(passwordFile)) {
                    return new Credential(null, Credential.Source.ABSENT, passwordFile);
                }
            } catch (IOException inspectionFailure) {
                throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                        "The " + store.description() + " password file [" + passwordFile
                                + "] cannot be inspected [cause=" + inspectionFailure
                                + "]. Fix the path's permissions or restore the password file.");
            }
            throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                    "The " + store.description() + " password file [" + passwordFile
                            + "] is occupied by something that is not a readable password file."
                            + " Restore the password file before starting the service.");
        }
        String filed = readPasswordFile(store, passwordFile);
        return filed == null
                ? new Credential(null, Credential.Source.FILE_EMPTY, passwordFile)
                : new Credential(filed, Credential.Source.FILE, passwordFile);
    }

    /**
     * A password file that is there but cannot be read refuses as the file's fault, never as a
     * missing password.
     */
    private static String readPasswordFile(Store store, Path passwordFile) {
        try {
            return HarmonyStorePasswordFile.read(passwordFile);
        } catch (DomibusCertificateException unreadable) {
            throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                    "The " + store.description() + " password file [" + passwordFile + "] exists but cannot be read"
                            + " [cause=" + unreadable.getCause() + "]. This is a fault of the file, not of the"
                            + " password: fix its permissions, or restore it from your security-directory backup.");
        }
    }

    // --- The assessment pass -------------------------------------------------------------------

    /**
     * A keystore about to be generated needs its certificate subject, so a missing one refuses here
     * in the assessment rather than surfacing after sibling material was written.
     */
    private void requireSubjectWhenGenerating(Material tls, StoreState keystore) {
        if (!keystore.present()) {
            requiredDistinguishedName(tls);
        }
    }

    /**
     * A store about to be created is created under a password that can be settled and that every
     * store format accepts. A supplied empty password refuses: nothing is created under no password,
     * and no other source is tried in its place. A password file that is empty refuses the same way
     * and is never replaced. A password outside printable ASCII refuses whatever the store format,
     * see {@link HarmonyStoreFile#isPrintableAscii}. Material that already exists is not judged
     * here: it either opens or it refuses as a rejected password.
     */
    private void requireNewStorePasswords(Material tls, StoreState keystore, StoreState truststore) {
        for (StoreState state : List.of(keystore, truststore)) {
            if (state.present()) {
                continue;
            }
            String subject = state.store().description() + " password";
            requireNewMaterialPassword(state.credential(), subject, state.store().path(),
                    Reason.STORE_PASSWORD_REJECTED, state.credential().chain(state.store().description()));
        }
        if (!keystore.present()) {
            requireNewMaterialPassword(keyEntryCredential(tls, keystore), keystore.store().description() + " key password",
                    keystore.store().path(), Reason.KEY_ENTRY_PASSWORD_REJECTED, keyEntryPasswordChain(tls, keystore));
        }
    }

    private void requireNewMaterialPassword(Credential credential, String subject, Path storePath, Reason rejected,
                                            String chainSentence) {
        if (credential.empty()) {
            throw new HarmonyProvisionRefusal(rejected, subject + " validation failed: a nonempty password is required"
                    + " to create it. [store=" + storePath + "] " + chainSentence);
        }
        if (!HarmonyStoreFile.isPrintableAscii(credential.password())) {
            throw new HarmonyProvisionRefusal(Reason.STORE_PASSWORD_NOT_ASCII,
                    subject + " validation failed: store material is never created under a password"
                            + " carrying characters outside printable ASCII. [store=" + storePath + "] "
                            + chainSentence);
        }
    }

    /**
     * Every store already on disk opens with the password selected for it. This is what turns a
     * password the platform can no longer resolve into a refusal naming the channel it looked at,
     * instead of a connector that starts and fails on its first handshake. A store that cannot be
     * read at all refuses as its own fault, see {@link HarmonyStoreFile#opens}.
     */
    private void requireExistingStoresOpen(StoreState keystore, StoreState truststore) {
        for (StoreState state : List.of(keystore, truststore)) {
            if (!state.present()) {
                continue;
            }
            Store store = state.store();
            String password = state.credential().password();
            boolean opens;
            try {
                opens = password != null
                        && HarmonyStoreFile.opens(store.path(), store.type(), store.description(), password);
            } catch (DomibusCertificateException fileFault) {
                throw new HarmonyProvisionRefusal(Reason.STORE_UNREADABLE,
                        "The " + store.description() + " at [" + store.path() + "] exists but cannot be"
                                + " read [cause=" + fileFault.getCause() + "]. This is a fault of the"
                                + " file, not of its password: fix the file's permissions, or restore"
                                + " it from your security-directory backup.");
            }
            if (!opens) {
                throw new HarmonyProvisionRefusal(Reason.STORE_PASSWORD_REJECTED,
                        store.description() + " validation failed. [store=" + store.path() + "] "
                                + state.credential().chain(store.description()) + HarmonyStoreFile.nonAsciiHint(password));
            }
        }
    }

    // --- The writing pass ----------------------------------------------------------------------

    /**
     * Brings the material to completion: a location holding nothing receives a generated store, and
     * nothing else is written. A node that waited for the generation lock says what it found instead
     * of staying silent, which is what tells a real arbitration from a sequential boot.
     */
    private void prepare(Material tls, StoreState keystore, StoreState truststore) {
        X509Certificate generated = null;
        if (!keystore.present()) {
            generated = createKeystore(tls, keystore);
        }
        if (!truststore.present()) {
            X509Certificate own = keystore.present() ? keystoreCertificate(tls, keystore) : generated;
            createTruststore(tls, truststore, own);
        }
        if (keystore.present() && truststore.present()) {
            info("TLS material found on this volume: keystore and truststore present, nothing generated.");
        }
    }

    /**
     * Generates the keystore and exports its certificate, the one place the export is written: the
     * certificate is the generation's own, so the file beside the stores is true at the moment it is
     * written and is never maintained afterwards.
     */
    private X509Certificate createKeystore(Material tls, StoreState keystore) {
        Store store = keystore.store();
        noticeDeclaredLocation(store);
        String password = settleStorePassword(keystore);
        String keyEntryPassword = tls.suppliedKeyPassword() != null ? tls.suppliedKeyPassword() : password;
        info("Creating new " + store.description() + ".");
        KeyPair keyPair = HarmonyCertificateGenerator.generateKeyPair();
        X509Certificate certificate = HarmonyCertificateGenerator.selfSignedCertificate(CertificateProfile.TLS_ENDPOINT,
                keyPair, requiredDistinguishedName(tls), tls.subjectAlternativeName());
        KeyStore created = HarmonyStoreFile.emptyStore(store.type(), store.description());
        HarmonyStoreFile.putKeyEntry(created, tls.keyAlias(), keyPair, certificate, keyEntryPassword);
        HarmonyStoreFile.saveNew(store.path(), store.description(), created, password);
        requireCreatedStoreHoldsAlias(store, password, tls.keyAlias());
        HarmonyStoreFile.writeCertificate(tls.exportedCertificate(), certificate);
        info("Exported the TLS certificate to [" + tls.exportedCertificate() + "].");
        return certificate;
    }

    /**
     * The truststore is born holding this node's own endpoint certificate, the self-send
     * convention. The certificate comes from the keystore, the one generated just above or the one
     * already there, never from the exported file, so the two are the same bytes by construction.
     * A keystore whose alias holds no certificate leaves the truststore empty, which is said.
     */
    private void createTruststore(Material tls, StoreState truststore, X509Certificate own) {
        Store store = truststore.store();
        noticeDeclaredLocation(store);
        String password = settleStorePassword(truststore);
        info("Creating new " + store.description() + ".");
        KeyStore created = HarmonyStoreFile.emptyStore(store.type(), store.description());
        if (own != null) {
            HarmonyStoreFile.putTrustedCertificate(created, tls.keyAlias(), own);
        }
        HarmonyStoreFile.saveNew(store.path(), store.description(), created, password);
        if (own != null) {
            requireCreatedStoreHoldsAlias(store, password, tls.keyAlias());
        } else if (!HarmonyStoreFile.opens(store.path(), store.type(), store.description(), password)) {
            throw new IllegalStateException("The " + store.description() + " just created at ["
                    + store.path() + "] does not open with the password beside it.");
        }
    }

    /**
     * The certificate under the material's alias in the keystore already there, or null when the
     * alias is not there, which an administration console replacement legitimately causes.
     */
    private X509Certificate keystoreCertificate(Material tls, StoreState keystore) {
        Store store = keystore.store();
        KeyStore opened = HarmonyStoreFile.open(store.path(), store.type(), store.description(),
                keystore.credential().password());
        X509Certificate certificate = HarmonyStoreFile.certificateOf(opened, tls.keyAlias());
        if (certificate == null) {
            info("Alias '" + tls.keyAlias() + "' is not in the " + store.description() + ": its certificate may"
                    + " have been replaced through the administration console, so the new TLS truststore is created"
                    + " without it.");
        }
        return certificate;
    }

    private void requireCreatedStoreHoldsAlias(Store store, String password, String alias) {
        KeyStore created = HarmonyStoreFile.open(store.path(), store.type(), store.description(), password);
        if (HarmonyStoreFile.certificateOf(created, alias) == null) {
            throw new IllegalStateException("The " + store.description() + " just created at [" + store.path()
                    + "] does not hold the alias '" + alias + "'.");
        }
    }

    /** A store generated at a location the operator declared says so, naming the governing input. */
    private void noticeDeclaredLocation(Store store) {
        if (store.declaredPathInput() != null) {
            info("Warning: the " + store.description() + " is being created at [" + store.path() + "], a location"
                    + " declared through " + store.declaredPathInput() + " where no store was found.");
        }
    }

    // --- The password chain, and the sentences that name it -------------------------------------

    /**
     * The password of a store about to be created: a selected password is used as it is and never
     * written down, and with none a fresh password is generated and written before the store it
     * opens, so an interrupted generation is one a re-run completes under the same password. An
     * empty selection never reaches here: the assessment refused it.
     */
    private String settleStorePassword(StoreState state) {
        Credential credential = state.credential();
        if (credential.password() != null) {
            return credential.password();
        }
        String generated = HarmonyPasswordGenerator.generate();
        HarmonyStorePasswordFile.write(credential.passwordFile(), generated);
        return generated;
    }

    /** The key entries open under the supplied key password, else under the keystore's own. */
    private static Credential keyEntryCredential(Material tls, StoreState keystore) {
        if (tls.suppliedKeyPassword() != null) {
            return new Credential(tls.suppliedKeyPassword(), Credential.Source.SUPPLIED, null);
        }
        return keystore.credential();
    }

    /** Which channel feeds the key entries' password: the key variable, else the keystore's own chain. */
    private static String keyEntryPasswordChain(Material tls, StoreState keystore) {
        if (tls.suppliedKeyPassword() != null) {
            return String.format("The %s key password came from the operator environment.", keystore.store().description());
        }
        return String.format("The %s key entries open under the keystore's own password. %s",
                keystore.store().description(), keystore.credential().chain(keystore.store().description()));
    }

    /**
     * A password supplied for a store beside a password file the platform wrote earlier: the file
     * is neither read nor compared, and the start says so once, so the file's later disappearance
     * is no surprise and its content is not mistaken for the credential in use.
     */
    private void noticeUnusedPasswordFiles(Material tls) {
        for (Store store : tls.stores()) {
            Path passwordFile = storePasswordFile(store);
            if (store.suppliedPassword() == null || !HarmonyStorePasswordFile.exists(passwordFile)) {
                continue;
            }
            String companion = store.passwordPointer();
            if (companion != null && Paths.get(companion).toAbsolutePath().normalize()
                    .equals(passwordFile.toAbsolutePath().normalize())) {
                continue;
            }
            info("The " + store.description() + " password came from " + store.passwordSource() + ", the file [" + passwordFile
                    + "] is left unused.");
        }
    }

    private static Path storePasswordFile(Store store) {
        return HarmonyStorePasswordFile.storePasswordFile(store.path());
    }

    private String requiredDistinguishedName(Material tls) {
        String distinguishedName = tls.distinguishedName();
        if (distinguishedName == null || distinguishedName.isBlank()) {
            throw new HarmonyProvisionRefusal(Reason.CERTIFICATE_SUBJECT_MISSING,
                    "The subject of the TLS certificate was not passed to the provisioning run,"
                            + " which cannot generate a certificate without it.");
        }
        return distinguishedName;
    }

    private void info(String message) {
        System.out.println(message);
    }
}
