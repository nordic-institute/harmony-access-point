package eu.domibus.core.property.tools;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.core.property.HarmonyPropertyScope;
import eu.domibus.core.property.env.HarmonyEnvironmentNames;
import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.env.HarmonyProvenance.Channel;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;
import eu.domibus.core.property.store.HarmonyStoreExclusions;
import eu.domibus.plugin.environment.DomibusEnvironmentConstants;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_BROKER_HOST;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_CONNECTOR_PORT;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_EMBEDDED_CONFIGURATION_FILE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_TLS_KEY_STORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_TRANSPORT_CONNECTOR_URI;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_REPLICA_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_REPLICA_URL;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_QUARTZ_DATASOURCE_URL;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DATASOURCE_URL;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_PROPERTIES;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_QUARTZ_DATASOURCE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEYSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILES_ACTIVE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SENDER_TRUST_VALIDATION_EXPRESSION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_TASK_EXECUTOR_THREAD_COUNT;

/** The migration decision table, evaluated independently for each supplied origin. */
final class HarmonyConfigImportClassification {

    private static final String DATABASE_TLS_MODE_VARIABLE = "HARMONY_DB_TLS_MODE";

    enum Outcome {
        IMPORT("import"), KEPT("kept"), SKIP("skip"), CUSTODY("custody"),
        NOT_CARRIED("not carried"), CARRIED("carried"), SUPERSEDED("superseded"),
        CHANGED("changed"), REFUSE("refuse");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }
    }

    /** One origin entry to write as a store row. */
    record ImportedRow(String property, String value) {
    }

    /** An outcome and its report suffix, carrying a row only when it is to be imported. */
    record ReportLine(Outcome outcome, String suffix, ImportedRow row) {
        String text() {
            return outcome.label + suffix;
        }
    }

    /**
     * What the deployment gives the evaluation.
     *
     * @param provenance         the resolved environment the tool runs in
     * @param factoryDefaults    the two factory bags of the application
     * @param deploymentVariables the catalog variable of each property key the deployment prepares from
     *                            catalog names only
     * @param installerVariables  the variables the package installer carries, which are no decision
     *                            of the operator
     * @param originHome          the path the origin called its configuration location
     */
    record Deployment(HarmonyProvenance provenance, Map<String, String> factoryDefaults,
                      Map<String, String> deploymentVariables, Set<String> installerVariables, String originHome) {
    }

    /** The outcome of every entry, in name order. */
    record Evaluation(List<ReportLine> lines) {

        boolean refused() {
            return lines.stream().anyMatch(line -> line.outcome() == Outcome.REFUSE);
        }

        List<ImportedRow> rows() {
            return lines.stream().filter(line -> line.outcome() == Outcome.IMPORT)
                    .map(ReportLine::row).toList();
        }

        List<ImportedRow> missingRows(Map<String, String> stored) {
            return rows().stream().filter(row -> !stored.containsKey(row.property())).toList();
        }

        /** Prints existing global rows as kept, without changing the classified outcomes. */
        void print(Map<String, String> stored) {
            Set<ImportedRow> missing = new HashSet<>(missingRows(stored));
            for (ReportLine line : lines) {
                ReportLine reported = line;
                if (line.outcome() == Outcome.IMPORT && !missing.contains(line.row())) {
                    boolean differs = !Objects.equals(stored.get(line.row().property()), line.row().value());
                    reported = new ReportLine(Outcome.KEPT,
                            " [" + line.row().property() + "]: a stored row already exists and prevails."
                                    + (differs ? " Its value differs from the 2.x configuration." : ""), null);
                }
                System.out.println(reported.text());
            }
        }
    }

    /** Judges the origin using the supplied deployment without reading files or a database. */
    static Evaluation evaluate(Map<String, String> origin, Deployment deployment) {
        return new HarmonyConfigImportClassification(origin, deployment).run();
    }

    private static final String PACKAGING_CONSTANT = DomibusEnvironmentConstants.DOMIBUS_ENVIRONMENT_SERVER_NAME;

    /** Handed over to the secret files by the migration itself, never through this tool. */
    private static final Set<String> IDENTITY_PASSWORDS = Set.of(DOMIBUS_SECURITY_KEYSTORE_PASSWORD,
            DOMIBUS_SECURITY_KEY_PRIVATE_PASSWORD, DOMIBUS_SECURITY_TRUSTSTORE_PASSWORD);

    /** The 2.x security profile names. Harmony 3.0.0 reads none of them. */
    private static final Set<String> PROFILE_BLOCK = profileBlock();

    private static final String SINGLE_TRUST_EXPRESSION = "domibus.sender.trust.validation.expression";
    private static final String RENAMED_METRICS_PREFIX = "domibus.metrics.sl4j.";
    private static final String METRICS_PREFIX = "domibus.metrics.slf4j.";

    /** A 2.x name and the name Harmony 3.0.0 reads the same setting under. */
    private static final Map<String, String> SUCCESSORS = Map.ofEntries(
            Map.entry("domibus.UI.title.name", "domibus.ui.title.name"),
            Map.entry("domibus.ui.resend.action.enabled.received.minutes", "domibus.ui.resend.action.enabled.delay.minutes"),
            Map.entry("domibus.alert.sender.smtp.url", "domibus.mail.smtp.url"),
            Map.entry("domibus.alert.sender.smtp.port", "domibus.mail.smtp.port"),
            Map.entry("domibus.alert.sender.smtp.user", "domibus.mail.smtp.user"),
            Map.entry("domibus.alert.sender.smtp.password", "domibus.mail.smtp.password"),
            Map.entry("domibus.ongoingMessagesSanitizing.alert.email.subject", "domibus.ongoingMessagesSanitizing.alert.mail.subject"),
            Map.entry("domibus.ongoingMessagesSanitizing.alert.email.body", "domibus.ongoingMessagesSanitizing.alert.mail.body"),
            Map.entry(SINGLE_TRUST_EXPRESSION, DOMIBUS_SENDER_TRUST_VALIDATION_EXPRESSION));

    private static final Set<String> RETIRED_CACERTS = Set.of("domibus.cacerts.download.enabled",
            "domibus.cacerts.validation.enabled");

    private static final Set<String> RETIRED = Set.of(
            "domibus.quartz.trigger.blocked.duration",
            "messageFactoryClass",
            "domibus.fourcornermodel.enabled",
            "domibus.cacerts.download.enabled",
            "domibus.cacerts.validation.enabled",
            "domibus.ongoingMessagesSanitizing.worker.cron",
            "domibus.ongoingMessagesSanitizing.worker.delay.hours",
            "domibus.datetime.pattern.onreceiving",
            "domibus.datetime.pattern.onreceiving.useStandardFormat",
            "domibus.pmode.validation.action.pattern",
            "domibus.pmode.validation.service.type.pattern",
            "domibus.pmode.validation.service.value.pattern",
            "domibus.pull.force_by_mpc",
            "domibus.dynamicdiscovery.peppolclient.mode",
            "domibus.party.finalRecipient.cleanup.cron",
            "domibus.party.finalRecipient.cleanup.olderThan.days");

    private static final Set<String> NEVER_READ_BY_HARMONY = Set.of("domibus.backup.preserveFileDate",
            "domibus.security.bc.provider.order", "domibus.cluster.command.cronExpression");

    private static final String DATABASE_SERVER_NAME = "domibus.database.serverName";
    private static final String DATABASE_PORT = "domibus.database.port";
    private static final String DATABASE_SCHEMA = "domibus.database.schema";

    /**
     * The keys whose 3.0.0 setting is a platform variable that publishes no property key. The
     * variable is what Harmony 3.0.0 runs with, what the operator declares and what a
     * refusal names.
     */
    private static final Map<String, String> PLATFORM_VARIABLES = Map.of(
            ACTIVE_MQ_BROKER_HOST, "HARMONY_BROKER_HOST",
            ACTIVE_MQ_CONNECTOR_PORT, "HARMONY_BROKER_JMX_PORT",
            DATABASE_SERVER_NAME, "HARMONY_DB_HOST",
            DATABASE_PORT, "HARMONY_DB_PORT");

    /** Read once while the application is assembled, so a stored row never reaches their reader. */
    private static final Set<String> READ_BEFORE_STORE = Set.of(DOMIBUS_TASK_EXECUTOR_THREAD_COUNT,
            DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED);

    private static final String DATASOURCE_PREFIX = "domibus.datasource.";
    private static final String JPA_PROPERTY_PREFIX = DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY + ".";

    /** The files the migration copies to the place their 3.0.0 reader looks. */
    private static final Set<String> PLACED_FILES = Set.of(DOMIBUS_SECURITY_KEYSTORE_LOCATION,
            DOMIBUS_SECURITY_TRUSTSTORE_LOCATION, DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION);

    private static final String ORIGIN_HOME_PLACEHOLDER = "${domibus.config.location}";

    /** The lines the 2.x installer wrote under the JPA prefix, each by its exact value. */
    private static final Map<String, String> INSTALLER_JPA_LINES = Map.of(
            JPA_PROPERTY_PREFIX + "hibernate.dialect", "org.hibernate.dialect.MySQL8Dialect",
            JPA_PROPERTY_PREFIX + "hibernate.id.new_generator_mappings", "false",
            JPA_PROPERTY_PREFIX + "hibernate.connection.driver_class", "com.mysql.cj.jdbc.Driver");

    private static final String INSTALLER_BROKER_FILE = "/internal/activemq.xml";
    private static final String INSTALLER_BROKER_FILE_SCHEME = "file:///";

    private static final String INSTALLER_URL_PLACEHOLDER_BASE =
            "jdbc:mysql://${domibus.database.serverName}:${domibus.database.port}/${domibus.database.schema}";

    /** The parameter strings the 2.x installer wrote after the base, each with the TLS posture it states. */
    private static final Map<String, String> INSTALLER_URL_PARAMETERS = Map.of(
            "?sslMode=preferred&allowPublicKeyRetrieval=true&useLegacyDatetimeCode=false&serverTimezone=UTC", "preferred",
            "?sslMode=disabled&allowPublicKeyRetrieval=true&useLegacyDatetimeCode=false&serverTimezone=UTC", "disabled",
            "?sslMode=preferred&useLegacyDatetimeCode=false&serverTimezone=UTC", "preferred",
            "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC", "disabled");

    /**
     * The passwords the server module declares and types, in a class this module cannot load.
     * Harmony 3.0.0 knows each of them, and each is a secret wherever this tool meets it.
     */
    private static final Set<String> SERVER_MODULE_PASSWORDS = Set.of(DOMIBUS_DATASOURCE_PASSWORD,
            DOMIBUS_DATASOURCE_REPLICA_PASSWORD, DOMIBUS_QUARTZ_DATASOURCE_PASSWORD, ACTIVE_MQ_JMX_PASSWORD,
            ACTIVE_MQ_PASSWORD, ACTIVE_MQ_TLS_KEY_STORE_PASSWORD);

    /** A URL can carry a credential, so a refusal prints neither side of these, as for the main URL. */
    private static final Set<String> SERVER_MODULE_URLS = Set.of(DOMIBUS_DATASOURCE_REPLICA_URL,
            DOMIBUS_QUARTZ_DATASOURCE_URL);

    private static final String PASSWORD_SUFFIX = "password";

    private static final String INSTALLER_BROKER_TRANSPORT = "vm://localhost";

    private static final Map<String, DomibusPropertyMetadata> APPLICATION_METADATA =
            new CorePropertyMetadataManagerImpl().getKnownProperties();

    private final TreeMap<String, String> origin;
    private final Deployment deployment;
    private final Set<String> encryptedByApplication;
    private final List<ReportLine> lines = new ArrayList<>();

    private HarmonyConfigImportClassification(Map<String, String> origin, Deployment deployment) {
        this.origin = new TreeMap<>(origin);
        this.deployment = deployment;
        String names = deployment.factoryDefaults().get(DOMIBUS_PASSWORD_ENCRYPTION_PROPERTIES);
        this.encryptedByApplication = names == null ? Set.of() : Stream.of(names.split(","))
                .filter(name -> !name.isBlank()).map(String::trim).collect(Collectors.toSet());
    }

    private static Set<String> profileBlock() {
        Set<String> block = new HashSet<>();
        for (String algorithm : List.of("rsa", "ecc")) {
            for (String use : List.of("sign", "decrypt")) {
                for (String attribute : List.of("alias", "password", "type")) {
                    block.add("domibus.security.key.private." + algorithm + "." + use + "." + attribute);
                }
            }
        }
        block.add("domibus.security.profile.order");
        return Set.copyOf(block);
    }

    private Evaluation run() {
        boolean profilesDecided = operatorFeedOf(DOMIBUS_SECURITY_PROFILES_ACTIVE).isPresent();
        if (!profilesDecided) {
            refuseProfileBlock();
        }
        origin.forEach((name, value) -> classify(name, value, profilesDecided));
        return new Evaluation(List.copyOf(lines));
    }

    private void refuseProfileBlock() {
        Set<String> found = new TreeSet<>(origin.keySet());
        found.retainAll(PROFILE_BLOCK);
        if (found.isEmpty()) {
            return;
        }
        report(Outcome.REFUSE, ": the 2.x configuration sets security profile properties that Harmony 3.0.0 does not read: "
                + String.join(", ", found) + ". Profiles are off unless HARMONY_IDENTITY_PROFILES_ENABLED is true, "
                + "and the keys of each profile are declared through "
                + "HARMONY_IDENTITY_{RSA,ECC}_{SIGN,DECRYPT}_{ALIAS,PASSWORD}. Declare HARMONY_IDENTITY_PROFILES_ENABLED "
                + "with either value to record your decision. The declaration configures no profile, no alias and "
                + "no key, and the migration validates none of it.");
    }

    private void classify(String name, String value, boolean profilesDecided) {
        if (PACKAGING_CONSTANT.equals(name)) {
            report(Outcome.SKIP, " [" + name + "]: a packaging constant of Harmony 3.0.0.");
        } else if (IDENTITY_PASSWORDS.contains(name)) {
            report(Outcome.CUSTODY, " [" + name + "]: the migration hands this password over to Harmony 3.0.0 itself.");
        } else if (PROFILE_BLOCK.contains(name)) {
            if (profilesDecided) {
                report(Outcome.NOT_CARRIED, " [" + name + "]: Harmony 3.0.0 does not read this name. "
                        + "Adapting the security profile configuration is yours.");
            }
        } else if (!classifyDroppedName(name, value)) {
            classifyDeclaredName(name, value);
        }
    }

    // --- Names Harmony 3.0.0 no longer declares -------------------------------------------

    private boolean classifyDroppedName(String name, String value) {
        String successor = successorOf(name);
        if (successor != null) {
            carryUnderSuccessor(name, value, successor);
        } else if (RETIRED.contains(name)) {
            report(Outcome.NOT_CARRIED, " [" + name + "]: Harmony 3.0.0 no longer reads this setting."
                    + (RETIRED_CACERTS.contains(name)
                    ? " domibus.security.tls.use.cacerts exists beside it and does not mean the same." : ""));
        } else if (NEVER_READ_BY_HARMONY.contains(name)) {
            report(Outcome.NOT_CARRIED, " [" + name + "]: no Harmony 2.x release read this name.");
        } else {
            return false;
        }
        return true;
    }

    private static String successorOf(String name) {
        if (name.startsWith(RENAMED_METRICS_PREFIX)) {
            return METRICS_PREFIX + name.substring(RENAMED_METRICS_PREFIX.length());
        }
        return SUCCESSORS.get(name);
    }

    private void carryUnderSuccessor(String name, String value, String successor) {
        boolean alsoSetByOrigin = origin.containsKey(successor);
        if (alsoSetByOrigin && origin.get(successor).equals(value)) {
            // the successor's own line gives the one outcome
            report(Outcome.CARRIED, " [" + name + "] as [" + successor + "].");
            return;
        }
        boolean splitBySuccessor = SINGLE_TRUST_EXPRESSION.equals(name) && value.contains(",");
        if (!alsoSetByOrigin && !splitBySuccessor) {
            report(Outcome.CARRIED, " [" + name + "] as [" + successor + "].");
            classifyDeclaredName(successor, value);
            return;
        }
        Optional<Feed> successorDeclaration = operatorFeedOf(successor);
        if (successorDeclaration.isPresent()) {
            report(Outcome.SUPERSEDED, " [" + name + "]: " + successorDeclaration.get().variableName() + " governs "
                    + successor + " in Harmony 3.0.0, and the 2.x value is not carried.");
        } else if (alsoSetByOrigin) {
            report(Outcome.REFUSE, " [" + name + "]: the 2.x configuration also sets its successor " + successor
                    + ", with another value. Declare " + declarationOf(successor) + " to decide the value of "
                    + successor + ".");
        } else {
            report(Outcome.REFUSE, " [" + name + "]: its value holds a comma, and its successor " + successor
                    + " reads a comma as a separator of expressions. Declare " + declarationOf(successor)
                    + " with the expressions you want.");
        }
    }

    // --- Names Harmony 3.0.0 declares ------------------------------------------------------

    private void classifyDeclaredName(String name, String value) {
        if (deploymentOwns(name)) {
            classifyDeploymentEntry(name, value);
            return;
        }
        if (metadataOf(name) == null && !deployment.factoryDefaults().containsKey(name)
                && !SERVER_MODULE_PASSWORDS.contains(name)) {
            report(Outcome.NOT_CARRIED, " [" + name + "]: neither Harmony 2.x nor Harmony 3.0.0 declares this name.");
            return;
        }
        Optional<Feed> declaration = operatorFeedOf(name);
        if (typedAsPassword(name) && !value.isEmpty() && !HarmonyOfflineConfigStore.encrypted(value)) {
            if (declaration.isPresent()) {
                report(Outcome.SUPERSEDED, superseded(name, declaration.get().variableName()));
            } else {
                report(Outcome.REFUSE, " [" + name + "]: the 2.x configuration holds this secret in clear and the migration "
                        + "does not carry it. Declare " + declarationOf(name) + ".");
            }
            return;
        }
        lines.add(new ReportLine(Outcome.IMPORT, " [" + name + "] as a stored configuration row."
                + declaration.map(feed -> " " + feed.variableName() + " governs this setting and masks the row.").orElse(""),
                new ImportedRow(name, value)));
    }

    /** The entry the application itself holds for the name, its own or the composable one above it. */
    private static DomibusPropertyMetadata metadataOf(String name) {
        DomibusPropertyMetadata own = APPLICATION_METADATA.get(name);
        if (own != null) {
            return own;
        }
        return APPLICATION_METADATA.values().stream()
                .filter(metadata -> metadata.isComposable() && name.startsWith(metadata.getName() + "."))
                .findFirst().orElse(null);
    }

    private boolean typedAsPassword(String name) {
        if (encryptedByApplication.contains(name) || SERVER_MODULE_PASSWORDS.contains(name)) {
            return true;
        }
        DomibusPropertyMetadata metadata = metadataOf(name);
        return metadata != null
                && (metadata.isEncrypted() || DomibusPropertyMetadata.Type.PASSWORD.name().equals(metadata.getType()));
    }

    // --- Settings the deployment owns ------------------------------------------------------

    private boolean deploymentOwns(String name) {
        return deployment.deploymentVariables().containsKey(name)
                || deployment.provenance().isDerived(name)
                || PLATFORM_VARIABLES.containsKey(name)
                || HarmonyStoreExclusions.excludes(name)
                || name.startsWith(DATASOURCE_PREFIX)
                || name.startsWith(JPA_PROPERTY_PREFIX)
                || READ_BEFORE_STORE.contains(name);
    }

    private void classifyDeploymentEntry(String name, String value) {
        if (DOMIBUS_DATASOURCE_URL.equals(name)) {
            classifyDatabaseUrl(value);
            return;
        }
        String platformVariable = PLATFORM_VARIABLES.get(name);
        String inForce = platformVariable != null
                ? deployment.provenance().environmentVariable(platformVariable) : valueInForce(name);
        Optional<String> declaration = platformVariable != null ? declaredPlatformVariable(platformVariable) : variableDecidingKey(name);
        if (value.equals(inForce)) {
            report(Outcome.SKIP, " [" + name + "]: Harmony 3.0.0 runs with the same value.");
        } else if (declaration.isPresent()) {
            report(Outcome.SUPERSEDED, superseded(name, declaration.get()));
        } else if (PLACED_FILES.contains(name) && insideOriginHome(value)) {
            report(Outcome.CUSTODY, " [" + name + "]: the migration places this file where Harmony 3.0.0 reads it.");
        } else if (value.equals(INSTALLER_JPA_LINES.get(name))) {
            report(Outcome.CHANGED, " [" + name + "]: Harmony 3.0.0 sets this itself.");
        } else if (ACTIVE_MQ_EMBEDDED_CONFIGURATION_FILE.equals(name) && installerBrokerFile(value)) {
            report(Outcome.CHANGED, " [" + name + "]: Harmony 3.0.0 builds its broker from its own configuration file. "
                    + "The 2.x file is conserved and not applied.");
        } else if (ACTIVE_MQ_TRANSPORT_CONNECTOR_URI.equals(name) && INSTALLER_BROKER_TRANSPORT.equals(value)) {
            report(Outcome.CHANGED, " [" + name + "]: Harmony 3.0.0 runs its embedded broker under the address it composes itself.");
        } else if (name.startsWith(JPA_PROPERTY_PREFIX) && catalogVariable(name).isEmpty()) {
            report(Outcome.NOT_CARRIED, " [" + name + "]: Harmony 3.0.0 reads this setting before its stored configuration, "
                    + "so the migration does not carry it. To keep it, declare it for the service yourself: an "
                    + "environment variable of this exact name where the platform admits one, or -D" + name
                    + "=<your value> in HARMONY_JVM_OPTS_EXTRA, which is the way on the Debian package. "
                    + "The migration does not check that declaration.");
        } else if (printsNoValue(name)) {
            report(Outcome.REFUSE, " [" + name + "]: the 2.x configuration sets a value that differs from the one Harmony "
                    + "3.0.0 runs with. Declare " + declarationOf(name) + " to decide the value.");
        } else {
            report(Outcome.REFUSE, " [" + name + "]: the 2.x configuration sets [" + value + "] and Harmony 3.0.0 runs with "
                    + shown(inForce) + ". Declare " + declarationOf(name) + " to decide the value.");
        }
    }

    /**
     * What a refusal must not print: a secret, a URL that can carry a credential, and any name
     * whose last segment ends in the word password. The last guard acts on the report only and
     * never on what an entry is.
     */
    private boolean printsNoValue(String name) {
        String lastSegment = name.substring(name.lastIndexOf('.') + 1);
        return typedAsPassword(name) || SERVER_MODULE_URLS.contains(name)
                || lastSegment.toLowerCase(Locale.ROOT).endsWith(PASSWORD_SUFFIX);
    }

    /**
     * The published value before the factory one. A factory value that refers to another key
     * equals nothing. A JPA property no catalog variable publishes is read by a reader that
     * enumerates the dotted spelling only, so no other spelling is a value in force for it.
     */
    private String valueInForce(String name) {
        Optional<String> declared = name.startsWith(JPA_PROPERTY_PREFIX) && catalogVariable(name).isEmpty()
                ? Optional.ofNullable(deployment.provenance().environmentVariable(name))
                : deployment.provenance().environmentValue(name);
        return declared.orElseGet(() -> {
            String factory = deployment.factoryDefaults().get(name);
            return factory == null || factory.contains("${") ? null : factory;
        });
    }

    private static String shown(String inForce) {
        return inForce == null ? "[] (no value)" : "[" + inForce + "]";
    }

    private boolean insideOriginHome(String value) {
        if (value.contains("/../") || value.endsWith("/..")) {
            return false;
        }
        return Stream.of(deployment.originHome(), ORIGIN_HOME_PLACEHOLDER)
                .anyMatch(home -> value.equals(home) || value.startsWith(home + "/"));
    }

    private boolean installerBrokerFile(String value) {
        return value.equals(INSTALLER_BROKER_FILE_SCHEME + ORIGIN_HOME_PLACEHOLDER + INSTALLER_BROKER_FILE)
                || value.equals(INSTALLER_BROKER_FILE_SCHEME + deployment.originHome() + INSTALLER_BROKER_FILE);
    }

    /**
     * The URL is recognized only as a whole line the 2.x installer wrote. Nothing here reads a
     * URL: its coordinates are the origin's own entries, each judged in its turn, and its
     * parameter string states the TLS posture.
     */
    private void classifyDatabaseUrl(String url) {
        Optional<String> declaration = variableDecidingKey(DOMIBUS_DATASOURCE_URL);
        if (declaration.isPresent()) {
            report(Outcome.SUPERSEDED, superseded(DOMIBUS_DATASOURCE_URL, declaration.get()));
            return;
        }
        String posture = installerPosture(url);
        if (posture == null) {
            report(Outcome.REFUSE, " [" + DOMIBUS_DATASOURCE_URL + "]: the 2.x configuration sets a database URL that is not "
                    + "one the Harmony 2.x installer wrote, and the migration does not interpret it. Declare "
                    + "HARMONY_DB_URL to decide the database of this installation.");
            return;
        }
        report(Outcome.CHANGED, " [" + DOMIBUS_DATASOURCE_URL + "]: Harmony 3.0.0 composes the database URL from its own settings.");
        String inForce = deployment.provenance().environmentVariable(DATABASE_TLS_MODE_VARIABLE);
        if (!posture.equals(inForce) && declaredPlatformVariable(DATABASE_TLS_MODE_VARIABLE).isEmpty()) {
            report(Outcome.REFUSE, " [database TLS posture]: the 2.x configuration sets [" + posture + "] and Harmony 3.0.0 "
                    + "runs with " + shown(inForce) + ". Declare " + DATABASE_TLS_MODE_VARIABLE + " to decide the value.");
        }
    }

    private String installerPosture(String url) {
        String host = origin.get(DATABASE_SERVER_NAME);
        String port = origin.get(DATABASE_PORT);
        String schema = origin.get(DATABASE_SCHEMA);
        if (!StringUtils.isNoneEmpty(host, port, schema)) {
            // the coordinates of a recognized URL are these three entries, each judged in its turn
            return null;
        }
        for (String base : List.of(INSTALLER_URL_PLACEHOLDER_BASE, "jdbc:mysql://" + host + ":" + port + "/" + schema)) {
            for (Map.Entry<String, String> parameters : INSTALLER_URL_PARAMETERS.entrySet()) {
                if (url.equals(base + parameters.getKey())) {
                    return parameters.getValue();
                }
            }
        }
        return null;
    }

    // --- Declarations ----------------------------------------------------------------------

    /** The operator-controlled feed that governs the key, whoever carries its variable. */
    private Optional<Feed> operatorFeedOf(String name) {
        return deployment.provenance().governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, name)
                .filter(Feed::operatorControlled);
    }

    /**
     * The variable through which the operator decided a deployment key. A variable the
     * installer carries is no decision. Under the JPA prefix a raw declaration counts only
     * in the dotted spelling, the one spelling its reader enumerates.
     */
    private Optional<String> variableDecidingKey(String name) {
        return operatorFeedOf(name)
                .filter(feed -> !deployment.installerVariables().contains(feed.variableName()))
                .filter(feed -> !name.startsWith(JPA_PROPERTY_PREFIX) || feed.channel() != Channel.RAW
                        || feed.variableName().equals(name))
                .map(Feed::variableName);
    }

    /** The platform variable itself, when the operator declared it and the installer does not carry it. */
    private Optional<String> declaredPlatformVariable(String variable) {
        Channel channel = deployment.provenance().classificationOf(variable);
        boolean declared = channel != null && channel.operatorControlled()
                && !deployment.installerVariables().contains(variable);
        return declared ? Optional.of(variable) : Optional.empty();
    }

    /** The catalog variable that publishes the key in the resolved environment, when one does. */
    private Optional<String> catalogVariable(String name) {
        return deployment.provenance().governingFeed(HarmonyPropertyScope.GLOBAL_SENTINEL, name)
                .filter(feed -> feed.channel() != Channel.RAW)
                .map(feed -> HarmonyEnvironmentSecret.variableName(feed.variableName()));
    }

    /** What a refusal tells the operator to declare for the key. */
    private String declarationOf(String name) {
        String platformVariable = PLATFORM_VARIABLES.get(name);
        if (platformVariable != null) {
            return platformVariable;
        }
        return catalogVariable(name)
                .or(() -> Optional.ofNullable(deployment.deploymentVariables().get(name)))
                .orElseGet(() -> "the environment variable " + HarmonyEnvironmentNames.publishedName(name));
    }

    private static String superseded(String name, String variable) {
        return " [" + name + "]: " + variable + " governs this setting in Harmony 3.0.0.";
    }

    private void report(Outcome outcome, String suffix) {
        lines.add(new ReportLine(outcome, suffix, null));
    }
}
