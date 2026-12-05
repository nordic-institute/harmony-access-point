package eu.domibus.core.certificate.provision;

import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * What the resolved environment declares about the TLS material: the two stores with their
 * locations, formats and supplied passwords, the key the keystore is generated with and where its
 * certificate is exported. The view the provisioning run assesses and acts on, assembled here and
 * nowhere else, with the source of every value named for the run's own lines.
 *
 * <p>A location is a location. The path variables say where each store lives, whoever set them,
 * and nothing about who owns a store or whether it may be generated is read from them. The
 * provenance of a path serves one sentence: a store generated at a location the operator declared
 * says so, naming the variable.
 *
 * <p>The certificate subject and its alternative name are not read here. They arrive as
 * arguments, because their defaults come from the machine's own name, which the boot script knows
 * and a pure configuration resolution deliberately does not.
 */
final class HarmonyTlsMaterialConfiguration {

    private final Map<String, String> environment;

    private final HarmonyEnvironmentSecret secrets;

    private final HarmonyProvenance provenance;

    private final String distinguishedName;

    private final String subjectAlternativeName;

    HarmonyTlsMaterialConfiguration(Map<String, String> environment, String distinguishedName,
                                    String subjectAlternativeName) {
        this.environment = environment;
        this.secrets = new HarmonyEnvironmentSecret(environment::get);
        this.distinguishedName = distinguishedName;
        this.subjectAlternativeName = subjectAlternativeName;
        // the provisioning run reads the resolved environment and nothing else: no system
        // properties, no classpath floor, so its decisions rest on what the boot script settled
        this.provenance = HarmonyProvenance.fromIndexes(HarmonyProvenance.parseIndexes(environment), environment, Map.of());
    }

    /**
     * The TLS material as declared. The passwords come from the curated variables and their
     * companions alone: the connector reads the same channels, so a raw spelling of the upstream
     * keys would set a password the connector never sees, and the key entries open under the key
     * variable else the store's own password, never under a file beside the keystore.
     */
    Material material() {
        return new Material(
                store("TLS keystore", "HARMONY_TLS_KEYSTORE_PATH", "HARMONY_TLS_KEYSTORE_TYPE",
                        "HARMONY_TLS_KEYSTORE_PASSWORD"),
                store("TLS truststore", "HARMONY_TLS_TRUSTSTORE_PATH", "HARMONY_TLS_TRUSTSTORE_TYPE",
                        "HARMONY_TLS_TRUSTSTORE_PASSWORD"),
                required("HARMONY_TLS_KEY_ALIAS"),
                secrets.read("HARMONY_TLS_KEY_PASSWORD"),
                distinguishedName,
                subjectAlternativeName,
                Paths.get(required("HARMONY_TLS_CERT_PATH")));
    }

    String required(String variable) {
        String declared = environment.get(variable);
        if (declared == null || declared.isBlank()) {
            throw new IllegalStateException("The resolved environment carries no " + variable
                    + ", without which the TLS material cannot be provisioned.");
        }
        return declared;
    }

    private Store store(String description, String pathVariable, String typeVariable, String passwordVariable) {
        String companion = HarmonyEnvironmentSecret.companionName(passwordVariable);
        String passwordSource = environment.get(passwordVariable) != null ? passwordVariable : companion;
        return new Store(description, Paths.get(required(pathVariable)), required(typeVariable),
                secrets.read(passwordVariable), declaredPathInput(pathVariable), passwordSource, environment.get(companion));
    }

    /**
     * The path variable's name when the operator set it, through its own name or a deprecated
     * alias, and null when its value is the catalog's or the platform's. A diagnostic input for the
     * line a generation at that location prints, never a decision.
     */
    private String declaredPathInput(String pathVariable) {
        Channel channel = provenance.classificationOf(pathVariable);
        boolean declared = channel != null && channel.operatorControlled();
        return declared ? pathVariable : null;
    }

    /**
     * The TLS material as the resolved environment declares it: a keystore holding the node's own
     * endpoint key, a truststore holding whom it trusts, and the certificate identity both are built
     * from. A truststore the run creates is born holding the node's own certificate, the self-send
     * convention, and the key entries open under the key variable else the store's own password.
     *
     * @param keystore               the store holding the node's own key and certificate
     * @param truststore             the store holding the certificates the node trusts
     * @param keyAlias               the alias the generated key and certificate take
     * @param suppliedKeyPassword    the password supplied for the key entries, null when no admitted
     *                               channel supplied one
     * @param distinguishedName      the subject of the generated certificate
     * @param subjectAlternativeName the SAN of the generated certificate, null when it carries none
     * @param exportedCertificate    where a generated keystore's public certificate is exported
     */
    record Material(Store keystore,
                    Store truststore,
                    String keyAlias,
                    String suppliedKeyPassword,
                    String distinguishedName,
                    String subjectAlternativeName,
                    Path exportedCertificate) {

        /** Both stores, for the checks that treat them alike. */
        List<Store> stores() {
            return List.of(keystore, truststore);
        }
    }

    /**
     * One store of the material.
     *
     * @param description       names the store in every operator-facing line
     * @param path              where the store file lives
     * @param type              the store format, as the store-type variable declares it
     * @param suppliedPassword  the password supplied for this store through its variable or the
     *                          file companion, the empty string included, null when no admitted
     *                          channel supplied one
     * @param declaredPathInput the path variable's name when the operator declared the location,
     *                          null otherwise, named by a generation at that location
     * @param passwordSource    the variable or companion named by the supplied-password notice
     * @param passwordPointer   the declared companion's path, even when the bare variable wins
     */
    record Store(String description,
                 Path path,
                 String type,
                 String suppliedPassword,
                 String declaredPathInput,
                 String passwordSource,
                 String passwordPointer) {
    }
}
