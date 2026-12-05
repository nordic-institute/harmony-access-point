package eu.domibus.core.property.tools;

import eu.domibus.core.property.env.HarmonyProvenance;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Deployment;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.Evaluation;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.ImportedRow;
import eu.domibus.core.property.tools.HarmonyConfigImportClassification.ReportLine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarmonyConfigImportClassificationTest {

    private static final String ORIGIN_HOME = "/etc/harmony-ap";
    private static final String JPA = "domibus.entityManagerFactory.jpaProperty.";

    private static final String PLACEHOLDER_BASE =
            "jdbc:mysql://${domibus.database.serverName}:${domibus.database.port}/${domibus.database.schema}";

    /** The lines of the factory bags these cases lean on. */
    private static final Map<String, String> FACTORY = Map.of(
            "domibus.alert.active", "false",
            "domibus.datasource.maxPoolSize", "10",
            JPA + "hibernate.connection.driver_class", "${domibus.datasource.driverClassName}",
            "domibus.password.encryption.properties", "domibus.proxy.password,domibus.mail.smtp.password");

    @TempDir
    Path tempDir;

    private static Map<String, String> entries(String... namesAndValues) {
        Map<String, String> entries = new LinkedHashMap<>();
        for (int index = 0; index < namesAndValues.length; index += 2) {
            entries.put(namesAndValues[index], namesAndValues[index + 1]);
        }
        return entries;
    }

    /** A resolved environment: the class indexes are read out of the same map, as the tool reads them. */
    private static HarmonyProvenance provenance(Map<String, String> environment) {
        return HarmonyProvenance.fromIndexes(HarmonyProvenance.parseIndexes(environment), environment, Map.of());
    }

    private static Deployment deployment(Map<String, String> environment) {
        return new Deployment(provenance(environment), FACTORY, Map.of(), Set.of(), ORIGIN_HOME);
    }

    private static Evaluation evaluate(Map<String, String> origin, Map<String, String> environment) {
        return HarmonyConfigImportClassification.evaluate(origin, deployment(environment));
    }

    private static List<String> report(Evaluation evaluation) {
        return evaluation.lines().stream().map(ReportLine::text).toList();
    }

    private static String onlyLine(Map<String, String> origin, Map<String, String> environment) {
        List<String> lines = report(evaluate(origin, environment));
        assertEquals(1, lines.size(), () -> "one line expected, got " + lines);
        return lines.get(0);
    }

    @Test
    void anOrdinaryEntryIsARowEvenWhenItEqualsTheFactoryValue() {
        Evaluation evaluation = evaluate(entries("domibus.alert.active", "false"), Map.of());

        assertEquals(List.of(new ImportedRow("domibus.alert.active", "false")), evaluation.rows());
        assertEquals(List.of("import [domibus.alert.active] as a stored configuration row."), report(evaluation));
        assertFalse(evaluation.refused());
    }

    @Test
    void anOrdinaryEntryTheOperatorDeclaresIsStillARowAndSaysItIsMasked() {
        Evaluation evaluation = evaluate(entries("domibus.alert.active", "true"),
                Map.of("DOMIBUS_ALERT_ACTIVE", "false"));

        assertEquals(List.of(new ImportedRow("domibus.alert.active", "true")), evaluation.rows());
        assertEquals(List.of("import [domibus.alert.active] as a stored configuration row. "
                + "DOMIBUS_ALERT_ACTIVE governs this setting and masks the row."), report(evaluation));
    }

    @Test
    void aNameReadThroughAComposableEntryIsAnOrdinaryRow() {
        assertEquals(List.of(new ImportedRow("domibus.alert.mail.smtp.timeout", "9000")),
                evaluate(entries("domibus.alert.mail.smtp.timeout", "9000"), Map.of()).rows());
    }

    @Test
    void aNameNeitherSideDeclaresIsNamedAndNotCarried() {
        Evaluation evaluation = evaluate(entries("acme.custom.setting", "1"), Map.of());

        assertEquals(List.of("not carried [acme.custom.setting]: neither Harmony 2.x nor Harmony 3.0.0 declares this name."),
                report(evaluation));
        assertTrue(evaluation.rows().isEmpty());
        assertFalse(evaluation.refused());
    }

    // --- Secrets -------------------------------------------------------------------------------

    @Test
    void aClearSecretIsRefusedAndItsValueIsNeverPrinted() {
        Evaluation evaluation = evaluate(entries("domibus.proxy.password", "s3cret"), Map.of());

        assertEquals(List.of("refuse [domibus.proxy.password]: the 2.x configuration holds this secret in clear and "
                + "the migration does not carry it. Declare the environment variable DOMIBUS_PROXY_PASSWORD."), report(evaluation));
        assertTrue(evaluation.refused());
        assertTrue(evaluation.rows().isEmpty());
    }

    @Test
    void aClearSecretTheOperatorDeclaresIsSupersededAndNotCarried() {
        Evaluation evaluation = evaluate(entries("domibus.proxy.password", "s3cret"),
                Map.of("DOMIBUS_PROXY_PASSWORD", "declared"));

        assertEquals(List.of("superseded [domibus.proxy.password]: DOMIBUS_PROXY_PASSWORD governs this setting in Harmony 3.0.0."),
                report(evaluation));
        assertTrue(evaluation.rows().isEmpty());
        assertFalse(evaluation.refused());
    }

    @Test
    void anEncryptedSecretIsCarriedAsItStands() {
        assertEquals(List.of(new ImportedRow("domibus.proxy.password", "ENC(abc)")),
                evaluate(entries("domibus.proxy.password", "ENC(abc)"), Map.of()).rows());
    }

    @Test
    void anEmptyPasswordHoldsNoSecretAndIsAnOrdinaryRow() {
        assertEquals(List.of(new ImportedRow("domibus.proxy.password", "")),
                evaluate(entries("domibus.proxy.password", ""), Map.of()).rows());
    }

    @Test
    void theIdentityPasswordsAreCustodyAndNeverARow() {
        Evaluation evaluation = evaluate(entries("domibus.security.keystore.password", "s3cret",
                "domibus.security.key.private.password", "s3cret", "domibus.security.truststore.password", "s3cret"), Map.of());

        assertEquals(3, report(evaluation).size());
        assertTrue(report(evaluation).stream().allMatch(line -> line.startsWith("custody [") && !line.contains("s3cret")));
        assertTrue(evaluation.rows().isEmpty());
        assertFalse(evaluation.refused());
    }

    // --- The deployment class ------------------------------------------------------------------

    @Test
    void aDeploymentEntryIsNeverARow() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_NODE_ID:domibus.node.id",
                "HARMONY_NODE_ID", "node1", "DOMIBUS_NODE_ID", "node1");
        Evaluation evaluation = evaluate(entries("domibus.node.id", "legacynode", "domibus.cache.location", "/opt/cache",
                "domibus.datasource.poolName", "legacy", "domibus.taskExecutor.threadCount", "50"), environment);

        assertTrue(evaluation.rows().isEmpty());
        assertTrue(evaluation.refused());
        assertEquals(4, report(evaluation).stream().filter(line -> line.startsWith("refuse [")).count());
    }

    @Test
    void aKeyTheDeploymentPreparesFromItsCatalogNameIsADeploymentEntry() {
        Deployment deployment = new Deployment(provenance(Map.of()), FACTORY,
                Map.of("domibus.alert.active", "HARMONY_ALERT_ENABLED"), Set.of(), ORIGIN_HOME);

        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(entries("domibus.alert.active", "true"), deployment);

        assertEquals(List.of("refuse [domibus.alert.active]: the 2.x configuration sets [true] and Harmony 3.0.0 runs with "
                + "[false]. Declare HARMONY_ALERT_ENABLED to decide the value."), report(evaluation));
    }

    @Test
    void thePublishedDefaultIsTheValueInForceBeforeTheFactoryOne() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DEFAULT_INDEX, "HARMONY_DB_POOL_MAX_SIZE:domibus.datasource.maxPoolSize",
                "HARMONY_DB_POOL_MAX_SIZE", "40", "DOMIBUS_DATASOURCE_MAXPOOLSIZE", "40");

        assertEquals("skip [domibus.datasource.maxPoolSize]: Harmony 3.0.0 runs with the same value.",
                onlyLine(entries("domibus.datasource.maxPoolSize", "40"), environment));
        assertEquals("refuse [domibus.datasource.maxPoolSize]: the 2.x configuration sets [10] and Harmony 3.0.0 runs "
                        + "with [40]. Declare HARMONY_DB_POOL_MAX_SIZE to decide the value.",
                onlyLine(entries("domibus.datasource.maxPoolSize", "10"), environment));
    }

    @Test
    void theFactoryValueIsTheValueInForceWhenNothingIsPublished() {
        assertEquals("skip [domibus.datasource.maxPoolSize]: Harmony 3.0.0 runs with the same value.",
                onlyLine(entries("domibus.datasource.maxPoolSize", "10"), Map.of()));
    }

    @Test
    void aValueHarmonySetsNowhereIsShownAsNoValue() {
        assertEquals("refuse [domibus.datasource.poolName]: the 2.x configuration sets [legacy] and Harmony 3.0.0 runs "
                        + "with [] (no value). Declare the environment variable DOMIBUS_DATASOURCE_POOLNAME to decide the value.",
                onlyLine(entries("domibus.datasource.poolName", "legacy"), Map.of()));
    }

    @Test
    void aCatalogDeclarationDecidesADeploymentEntry() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_POOL_MAX_SIZE:domibus.datasource.maxPoolSize",
                "HARMONY_DB_POOL_MAX_SIZE", "40", "DOMIBUS_DATASOURCE_MAXPOOLSIZE", "40");

        assertEquals("superseded [domibus.datasource.maxPoolSize]: HARMONY_DB_POOL_MAX_SIZE governs this setting in Harmony 3.0.0.",
                onlyLine(entries("domibus.datasource.maxPoolSize", "100"), environment));
    }

    @Test
    void aNativeDeclarationDecidesAKeyWithNoCatalogVariable() {
        Map<String, String> origin = entries("domibus.taskExecutor.threadCount", "50");

        assertEquals("refuse [domibus.taskExecutor.threadCount]: the 2.x configuration sets [50] and Harmony 3.0.0 runs "
                        + "with [] (no value). Declare the environment variable DOMIBUS_TASKEXECUTOR_THREADCOUNT to decide the value.",
                onlyLine(origin, Map.of()));
        assertEquals("superseded [domibus.taskExecutor.threadCount]: DOMIBUS_TASKEXECUTOR_THREADCOUNT governs this setting "
                + "in Harmony 3.0.0.", onlyLine(origin, Map.of("DOMIBUS_TASKEXECUTOR_THREADCOUNT", "200")));
    }

    @Test
    void aVariableTheInstallerCarriesDoesNotDecide() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_POOL_MAX_SIZE:domibus.datasource.maxPoolSize",
                "HARMONY_DB_POOL_MAX_SIZE", "40", "DOMIBUS_DATASOURCE_MAXPOOLSIZE", "40");
        Deployment deployment = new Deployment(provenance(environment), FACTORY, Map.of(), Set.of("HARMONY_DB_POOL_MAX_SIZE"), ORIGIN_HOME);

        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(entries("domibus.datasource.maxPoolSize", "100"), deployment);

        assertEquals(List.of("refuse [domibus.datasource.maxPoolSize]: the 2.x configuration sets [100] and Harmony 3.0.0 runs "
                + "with [40]. Declare HARMONY_DB_POOL_MAX_SIZE to decide the value."), report(evaluation));
    }

    @Test
    void aDifferingPasswordIsRefusedWithoutEitherValue() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_DB_PASSWORD:domibus.datasource.password",
                "HARMONY_DB_PASSWORD", "inForce", "DOMIBUS_DATASOURCE_PASSWORD", "inForce");

        assertEquals("refuse [domibus.datasource.password]: the 2.x configuration sets a value that differs from the one "
                        + "Harmony 3.0.0 runs with. Declare HARMONY_DB_PASSWORD to decide the value.",
                onlyLine(entries("domibus.datasource.password", "s3cret"), environment));
        assertEquals("refuse [domibus.quartz.datasource.password]: the 2.x configuration sets a value that differs from the "
                        + "one Harmony 3.0.0 runs with. Declare HARMONY_SCHEDULER_DB_PASSWORD to decide the value.",
                HarmonyConfigImportClassification.evaluate(entries("domibus.quartz.datasource.password", "s3cret"),
                        new Deployment(provenance(Map.of()), FACTORY,
                                Map.of("domibus.quartz.datasource.password", "HARMONY_SCHEDULER_DB_PASSWORD"), Set.of(),
                                ORIGIN_HOME)).lines().get(0).text());
    }

    @Test
    void thePackagingConstantIsLeftOut() {
        assertEquals("skip [domibus.environment.server.name]: a packaging constant of Harmony 3.0.0.",
                onlyLine(entries("domibus.environment.server.name", "tomcat"), Map.of()));
    }

    // --- The four keys judged through their platform variable ---------------------------------

    @ParameterizedTest
    @CsvSource({
            "activeMQ.broker.host,HARMONY_BROKER_HOST,broker1,localhost",
            "activeMQ.connectorPort,HARMONY_BROKER_JMX_PORT,2199,1199",
            "domibus.database.serverName,HARMONY_DB_HOST,db1,localhost",
            "domibus.database.port,HARMONY_DB_PORT,3307,3306"})
    void aPlaceholderKeyIsJudgedThroughItsPlatformVariable(String key, String variable, String originValue, String inForce) {
        Map<String, String> origin = entries(key, originValue);
        Map<String, String> byDefault = Map.of(variable, inForce);
        Map<String, String> declared = Map.of(variable, inForce, HarmonyProvenance.OPERATOR_INDEX, variable);

        assertEquals("refuse [" + key + "]: the 2.x configuration sets [" + originValue + "] and Harmony 3.0.0 runs with ["
                + inForce + "]. Declare " + variable + " to decide the value.", onlyLine(origin, byDefault));
        assertEquals("superseded [" + key + "]: " + variable + " governs this setting in Harmony 3.0.0.",
                onlyLine(origin, declared), "the refusal clears on the declaration it names");
        assertEquals("skip [" + key + "]: Harmony 3.0.0 runs with the same value.",
                onlyLine(entries(key, inForce), byDefault));
        assertEquals("refuse [" + key + "]: the 2.x configuration sets [" + originValue + "] and Harmony 3.0.0 runs with ["
                        + inForce + "]. Declare " + variable + " to decide the value.",
                HarmonyConfigImportClassification.evaluate(origin, new Deployment(provenance(declared), FACTORY, Map.of(), Set.of(variable),
                        ORIGIN_HOME)).lines().get(0).text(), "a variable the installer carries decides nothing");
        assertTrue(evaluate(origin, declared).rows().isEmpty());
    }

    @Test
    void aSpellingOfTheNativeKeyDoesNotDecideAPlaceholderKey() {
        assertTrue(evaluate(entries("activeMQ.broker.host", "broker1"),
                Map.of("HARMONY_BROKER_HOST", "localhost", "ACTIVEMQ_BROKER_HOST", "broker1")).refused());
    }

    // --- Placed files and the closed list ------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "domibus.security.keystore.location,HARMONY_IDENTITY_KEYSTORE_PATH",
            "domibus.security.truststore.location,HARMONY_IDENTITY_TRUSTSTORE_PATH",
            "domibus.password.encryption.key.location,HARMONY_ENCRYPTION_KEY_DIR"})
    void aPlacedFilePassesInsideTheOriginHomeAndIsRefusedOutsideIt(String key, String variable) {
        Deployment deployment = new Deployment(provenance(Map.of()), FACTORY, Map.of(key, variable), Set.of(), ORIGIN_HOME);
        String placed = "custody [" + key + "]: the migration places this file where Harmony 3.0.0 reads it.";

        assertEquals(List.of(placed), report(HarmonyConfigImportClassification.evaluate(
                entries(key, "${domibus.config.location}/keystores/store.p12"), deployment)));
        assertEquals(List.of(placed), report(HarmonyConfigImportClassification.evaluate(
                entries(key, ORIGIN_HOME + "/keystores/store.p12"), deployment)));
        for (String outside : List.of("/srv/elsewhere/store.p12", ORIGIN_HOME + "-other/store.p12",
                "${domibus.config.location}/../store.p12")) {
            Evaluation evaluation = HarmonyConfigImportClassification.evaluate(entries(key, outside), deployment);
            assertTrue(evaluation.refused(), outside);
            assertTrue(report(evaluation).get(0).startsWith("refuse [" + key + "]"), outside);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "hibernate.dialect,org.hibernate.dialect.MySQL8Dialect",
            "hibernate.id.new_generator_mappings,false",
            "hibernate.connection.driver_class,com.mysql.cj.jdbc.Driver"})
    void anInstallerJpaLinePassesByItsExactValueOnly(String name, String installerValue) {
        assertEquals("changed [" + JPA + name + "]: Harmony 3.0.0 sets this itself.",
                onlyLine(entries(JPA + name, installerValue), Map.of()));
        assertTrue(onlyLine(entries(JPA + name, installerValue + "x"), Map.of()).startsWith("not carried [" + JPA + name + "]"));
    }

    @Test
    void theInstallerBrokerFileIsReportedAsChangedByItsTwoExactValues() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_BROKER_CONFIG_PATH:activeMQ.embedded.configurationFile",
                "HARMONY_BROKER_CONFIG_PATH", "/etc/harmony-ap/activemq.xml",
                "ACTIVEMQ_EMBEDDED_CONFIGURATIONFILE", "file:///etc/harmony-ap/activemq.xml");
        String changed = "changed [activeMQ.embedded.configurationFile]: Harmony 3.0.0 builds its broker from its own "
                + "configuration file. The 2.x file is conserved and not applied.";
        String key = "activeMQ.embedded.configurationFile";

        assertEquals(changed, onlyLine(entries(key, "file:///${domibus.config.location}/internal/activemq.xml"), environment));
        assertEquals(changed, onlyLine(entries(key, "file:///" + ORIGIN_HOME + "/internal/activemq.xml"), environment));
        assertEquals("refuse [activeMQ.embedded.configurationFile]: the 2.x configuration sets [file:///srv/broker/activemq.xml] "
                        + "and Harmony 3.0.0 runs with [file:///etc/harmony-ap/activemq.xml]. Declare HARMONY_BROKER_CONFIG_PATH "
                        + "to decide the value.",
                onlyLine(entries(key, "file:///srv/broker/activemq.xml"), environment));
        assertTrue(onlyLine(entries(key, ORIGIN_HOME + "/internal/activemq.xml"), environment).startsWith("refuse ["),
                "the installer wrote the file scheme, a bare path is not its line");
    }

    // --- A JPA property the catalog does not carry ---------------------------------------------

    @Test
    void aJpaPropertyOutsideTheCatalogIsReportedAndNeverRefused() {
        String name = JPA + "hibernate.jdbc.time_zone";
        String notCarried = "not carried [" + name + "]: Harmony 3.0.0 reads this setting before its stored configuration, "
                + "so the migration does not carry it. To keep it, declare it for the service yourself: an environment "
                + "variable of this exact name where the platform admits one, or -D" + name + "=<your value> in "
                + "HARMONY_JVM_OPTS_EXTRA, which is the way on the Debian package. The migration does not check that declaration.";
        Map<String, String> origin = entries(name, "Europe/Helsinki");

        Evaluation undeclared = evaluate(origin, Map.of());
        assertEquals(List.of(notCarried), report(undeclared));
        assertFalse(undeclared.refused());
        assertTrue(undeclared.rows().isEmpty());

        assertEquals("superseded [" + name + "]: " + name + " governs this setting in Harmony 3.0.0.",
                onlyLine(origin, Map.of(name, "UTC")), "the dotted spelling is the one its reader enumerates");
        assertEquals(notCarried, onlyLine(origin,
                Map.of("DOMIBUS_ENTITYMANAGERFACTORY_JPAPROPERTY_HIBERNATE_JDBC_TIME_ZONE", "UTC")));
        assertEquals(notCarried, onlyLine(origin,
                Map.of("DOMIBUS_ENTITYMANAGERFACTORY_JPAPROPERTY_HIBERNATE_JDBC_TIME_ZONE", "Europe/Helsinki")),
                "an equal value in a spelling its reader never sees keeps nothing");
        assertEquals("skip [" + name + "]: Harmony 3.0.0 runs with the same value.",
                onlyLine(origin, Map.of(name, "Europe/Helsinki")));
    }

    @Test
    void aJpaPropertyTheCatalogCarriesGoesThroughTheRule() {
        String name = JPA + "hibernate.jdbc.batch_size";
        Map<String, String> byDefault = Map.of(
                HarmonyProvenance.DEFAULT_INDEX, "HARMONY_DB_BATCH_SIZE:" + name,
                "HARMONY_DB_BATCH_SIZE", "30", "DOMIBUS_ENTITYMANAGERFACTORY_JPAPROPERTY_HIBERNATE_JDBC_BATCH_SIZE", "30");
        Map<String, String> declared = Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_BATCH_SIZE:" + name,
                "HARMONY_DB_BATCH_SIZE", "30", "DOMIBUS_ENTITYMANAGERFACTORY_JPAPROPERTY_HIBERNATE_JDBC_BATCH_SIZE", "30");

        assertEquals("refuse [" + name + "]: the 2.x configuration sets [50] and Harmony 3.0.0 runs with [30]. Declare "
                + "HARMONY_DB_BATCH_SIZE to decide the value.", onlyLine(entries(name, "50"), byDefault));
        assertEquals("superseded [" + name + "]: HARMONY_DB_BATCH_SIZE governs this setting in Harmony 3.0.0.",
                onlyLine(entries(name, "50"), declared));
    }

    // --- The database URL ----------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "?sslMode=preferred&allowPublicKeyRetrieval=true&useLegacyDatetimeCode=false&serverTimezone=UTC,preferred",
            "?sslMode=disabled&allowPublicKeyRetrieval=true&useLegacyDatetimeCode=false&serverTimezone=UTC,disabled",
            "?sslMode=preferred&useLegacyDatetimeCode=false&serverTimezone=UTC,preferred",
            "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC,disabled"})
    void eachInstallerUrlIsRecognizedOnBothBasesWithItsPosture(String parameters, String posture) {
        Map<String, String> environment = Map.of("HARMONY_DB_TLS_MODE", posture, "HARMONY_DB_HOST", "db1",
                "HARMONY_DB_PORT", "3306");
        String changed = "changed [domibus.datasource.url]: Harmony 3.0.0 composes the database URL from its own settings.";

        for (String base : List.of(PLACEHOLDER_BASE, "jdbc:mysql://db1:3306/harmony")) {
            Evaluation evaluation = evaluate(entries("domibus.datasource.url", base + parameters,
                    "domibus.database.serverName", "db1", "domibus.database.port", "3306", "domibus.database.schema", "harmony"),
                    environment);
            assertTrue(report(evaluation).contains(changed), base);
            assertFalse(evaluation.refused(), base);
        }
    }

    /**
     * The coordinates of a recognized URL are the origin's own three entries: without one of them
     * nothing judges it.
     */
    @ParameterizedTest
    @ValueSource(strings = {"domibus.database.serverName", "domibus.database.port", "domibus.database.schema"})
    void anInstallerUrlIsNotRecognizedWithoutItsThreeCoordinates(String missing) {
        Map<String, String> origin = entries("domibus.database.serverName", "db1", "domibus.database.port", "3306",
                "domibus.database.schema", "harmony", "domibus.datasource.url",
                PLACEHOLDER_BASE + "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC");
        origin.remove(missing);

        List<String> lines = report(evaluate(origin, Map.of("HARMONY_DB_TLS_MODE", "disabled", "HARMONY_DB_HOST", "db1",
                "HARMONY_DB_PORT", "3306")));

        assertTrue(lines.contains("refuse [domibus.datasource.url]: the 2.x configuration sets a database URL that is not "
                + "one the Harmony 2.x installer wrote, and the migration does not interpret it. Declare HARMONY_DB_URL to "
                + "decide the database of this installation."), () -> "without " + missing + ": " + lines);
    }

    @Test
    void aUrlTheInstallerDidNotWriteIsRefusedAndNoPartOfItIsPrinted() {
        String refusal = "refuse [domibus.datasource.url]: the 2.x configuration sets a database URL that is not one the "
                + "Harmony 2.x installer wrote, and the migration does not interpret it. Declare HARMONY_DB_URL to decide "
                + "the database of this installation.";
        String installerParameters = "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC";
        Map<String, String> coordinates = entries("domibus.database.serverName", "db1", "domibus.database.port", "3306",
                "domibus.database.schema", "harmony");

        for (String url : List.of(
                "jdbc:mysql://other:3306/harmony" + installerParameters,
                "jdbc:mysql://db1:3306/harmony" + installerParameters + "&user=root&password=s3cret",
                PLACEHOLDER_BASE + "?useSSL=false",
                "jdbc:mariadb://db1:3306/harmony")) {
            Map<String, String> origin = new LinkedHashMap<>(coordinates);
            origin.put("domibus.datasource.url", url);
            List<String> lines = report(evaluate(origin, Map.of("HARMONY_DB_HOST", "db1", "HARMONY_DB_PORT", "3306")));
            assertTrue(lines.contains(refusal), () -> "refused: " + url);
            assertTrue(lines.stream().noneMatch(line -> line.contains("s3cret") || line.contains("jdbc:")));
        }
    }

    @Test
    void aRecognizedUrlStillMeetsThePostureRefusalAndTheRefusalOfACoordinateThatDiffers() {
        Evaluation evaluation = evaluate(entries(
                "domibus.datasource.url", PLACEHOLDER_BASE + "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC",
                "domibus.database.serverName", "db1", "domibus.database.port", "3306", "domibus.database.schema", "harmony"),
                Map.of("HARMONY_DB_TLS_MODE", "verify-full", "HARMONY_DB_HOST", "localhost", "HARMONY_DB_PORT", "3306"));

        assertEquals(List.of(
                "skip [domibus.database.port]: Harmony 3.0.0 runs with the same value.",
                "import [domibus.database.schema] as a stored configuration row.",
                "refuse [domibus.database.serverName]: the 2.x configuration sets [db1] and Harmony 3.0.0 runs with "
                        + "[localhost]. Declare HARMONY_DB_HOST to decide the value.",
                "changed [domibus.datasource.url]: Harmony 3.0.0 composes the database URL from its own settings.",
                "refuse [database TLS posture]: the 2.x configuration sets [disabled] and Harmony 3.0.0 runs with "
                        + "[verify-full]. Declare HARMONY_DB_TLS_MODE to decide the value."), report(evaluation));
    }

    @Test
    void thePostureRefusalClearsOnItsDeclarationUnlessTheInstallerCarriesIt() {
        Map<String, String> origin = entries("domibus.datasource.url",
                PLACEHOLDER_BASE + "?sslMode=disabled&useLegacyDatetimeCode=false&serverTimezone=UTC",
                "domibus.database.serverName", "db1", "domibus.database.port", "3306", "domibus.database.schema", "harmony");
        Map<String, String> declared = Map.of("HARMONY_DB_TLS_MODE", "verify-ca", "HARMONY_DB_HOST", "db1",
                "HARMONY_DB_PORT", "3306", HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_TLS_MODE");

        assertFalse(evaluate(origin, declared).refused());
        assertTrue(HarmonyConfigImportClassification.evaluate(origin, new Deployment(provenance(declared), FACTORY, Map.of(),
                Set.of("HARMONY_DB_TLS_MODE"), ORIGIN_HOME)).refused());
    }

    @Test
    void aDeclaredDatabaseUrlSupersedesTheOriginsWhateverItIs() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_DB_URL:domibus.datasource.url",
                "HARMONY_DB_URL", "jdbc:mariadb://db1/harmony", "DOMIBUS_DATASOURCE_URL", "jdbc:mariadb://db1/harmony");

        assertEquals("superseded [domibus.datasource.url]: HARMONY_DB_URL governs this setting in Harmony 3.0.0.",
                onlyLine(entries("domibus.datasource.url", "jdbc:mariadb://legacy/harmony?user=root&password=s3cret"), environment));
    }

    // --- The profile block ---------------------------------------------------------------------

    @Test
    void theProfileBlockIsRefusedInOneLineUntilTheSwitchIsDeclared() {
        Map<String, String> origin = entries("domibus.security.profile.order", "ECC,RSA",
                "domibus.security.key.private.rsa.sign.password", "s3cret",
                "domibus.security.key.private.ecc.decrypt.alias", "blue_gw_ecc_decrypt");

        Evaluation undecided = evaluate(origin, Map.of());
        assertEquals(List.of("refuse: the 2.x configuration sets security profile properties that Harmony 3.0.0 does not read: "
                + "domibus.security.key.private.ecc.decrypt.alias, domibus.security.key.private.rsa.sign.password, "
                + "domibus.security.profile.order. Profiles are off unless HARMONY_IDENTITY_PROFILES_ENABLED is true, and the "
                + "keys of each profile are declared through HARMONY_IDENTITY_{RSA,ECC}_{SIGN,DECRYPT}_{ALIAS,PASSWORD}. "
                + "Declare HARMONY_IDENTITY_PROFILES_ENABLED with either value to record your decision. The declaration "
                + "configures no profile, no alias and no key, and the migration validates none of it."), report(undecided));
        assertTrue(undecided.refused());

        Evaluation decided = evaluate(origin, Map.of(
                HarmonyProvenance.OPERATOR_INDEX, "HARMONY_IDENTITY_PROFILES_ENABLED:domibus.security.profiles.active",
                "HARMONY_IDENTITY_PROFILES_ENABLED", "false", "DOMIBUS_SECURITY_PROFILES_ACTIVE", "false"));
        assertEquals(List.of(
                "not carried [domibus.security.key.private.ecc.decrypt.alias]: Harmony 3.0.0 does not read this name. "
                        + "Adapting the security profile configuration is yours.",
                "not carried [domibus.security.key.private.rsa.sign.password]: Harmony 3.0.0 does not read this name. "
                        + "Adapting the security profile configuration is yours.",
                "not carried [domibus.security.profile.order]: Harmony 3.0.0 does not read this name. "
                        + "Adapting the security profile configuration is yours."), report(decided));
        assertFalse(decided.refused());
        assertTrue(decided.rows().isEmpty());
    }

    // --- Names Harmony 3.0.0 no longer declares ------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "domibus.UI.title.name,domibus.ui.title.name",
            "domibus.metrics.sl4j.reporter.enable,domibus.metrics.slf4j.reporter.enable",
            "domibus.metrics.sl4j.reporter.period.number,domibus.metrics.slf4j.reporter.period.number",
            "domibus.ui.resend.action.enabled.received.minutes,domibus.ui.resend.action.enabled.delay.minutes",
            "domibus.alert.sender.smtp.url,domibus.mail.smtp.url",
            "domibus.alert.sender.smtp.port,domibus.mail.smtp.port",
            "domibus.alert.sender.smtp.user,domibus.mail.smtp.user",
            "domibus.ongoingMessagesSanitizing.alert.email.subject,domibus.ongoingMessagesSanitizing.alert.mail.subject",
            "domibus.ongoingMessagesSanitizing.alert.email.body,domibus.ongoingMessagesSanitizing.alert.mail.body",
            "domibus.sender.trust.validation.expression,domibus.sender.trust.validation.expressions"})
    void aRenamedNameIsCarriedUnderItsSuccessor(String old, String successor) {
        Evaluation evaluation = evaluate(entries(old, "value"), Map.of());

        assertEquals(List.of("carried [" + old + "] as [" + successor + "].",
                "import [" + successor + "] as a stored configuration row."), report(evaluation));
        assertEquals(List.of(new ImportedRow(successor, "value")), evaluation.rows());
    }

    @Test
    void aRenamedSecretInClearMeetsTheSecretRuleUnderItsSuccessor() {
        assertEquals(List.of("carried [domibus.alert.sender.smtp.password] as [domibus.mail.smtp.password].",
                        "refuse [domibus.mail.smtp.password]: the 2.x configuration holds this secret in clear and the "
                                + "migration does not carry it. Declare the environment variable DOMIBUS_MAIL_SMTP_PASSWORD."),
                report(evaluate(entries("domibus.alert.sender.smtp.password", "s3cret"), Map.of())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"domibus.quartz.trigger.blocked.duration", "messageFactoryClass", "domibus.fourcornermodel.enabled",
            "domibus.ongoingMessagesSanitizing.worker.cron", "domibus.ongoingMessagesSanitizing.worker.delay.hours",
            "domibus.datetime.pattern.onreceiving", "domibus.datetime.pattern.onreceiving.useStandardFormat",
            "domibus.pmode.validation.action.pattern", "domibus.pmode.validation.service.type.pattern",
            "domibus.pmode.validation.service.value.pattern", "domibus.pull.force_by_mpc",
            "domibus.dynamicdiscovery.peppolclient.mode", "domibus.party.finalRecipient.cleanup.cron",
            "domibus.party.finalRecipient.cleanup.olderThan.days"})
    void aRetiredNameIsReportedAndNotCarried(String name) {
        Evaluation evaluation = evaluate(entries(name, "value"), Map.of());

        assertEquals(List.of("not carried [" + name + "]: Harmony 3.0.0 no longer reads this setting."), report(evaluation));
        assertTrue(evaluation.rows().isEmpty());
        assertFalse(evaluation.refused());
    }

    @ParameterizedTest
    @ValueSource(strings = {"domibus.cacerts.download.enabled", "domibus.cacerts.validation.enabled"})
    void theRetiredCacertsNamesPointAtTheSettingThatDoesNotMeanTheSame(String name) {
        assertEquals("not carried [" + name + "]: Harmony 3.0.0 no longer reads this setting. "
                        + "domibus.security.tls.use.cacerts exists beside it and does not mean the same.",
                onlyLine(entries(name, "true"), Map.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"domibus.backup.preserveFileDate", "domibus.security.bc.provider.order",
            "domibus.cluster.command.cronExpression"})
    void aNameNoHarmonyReleaseReadIsReportedAndNotCarried(String name) {
        assertEquals("not carried [" + name + "]: no Harmony 2.x release read this name.",
                onlyLine(entries(name, "value"), Map.of()));
    }

    @Test
    void aTrustExpressionWithACommaIsRefusedUntilItsSuccessorIsDeclared() {
        Map<String, String> origin = entries("domibus.sender.trust.validation.expression", "CN=a,O=b");

        Evaluation undeclared = evaluate(origin, Map.of());
        assertEquals(List.of("refuse [domibus.sender.trust.validation.expression]: its value holds a comma, and its successor "
                + "domibus.sender.trust.validation.expressions reads a comma as a separator of expressions. Declare the "
                + "environment variable DOMIBUS_SENDER_TRUST_VALIDATION_EXPRESSIONS with the expressions you want."),
                report(undeclared));
        assertTrue(undeclared.refused());

        Evaluation declared = evaluate(origin, Map.of(
                HarmonyProvenance.OPERATOR_INDEX,
                "HARMONY_TRUST_SENDER_CERT_SUBJECT_PATTERNS:domibus.sender.trust.validation.expressions",
                "HARMONY_TRUST_SENDER_CERT_SUBJECT_PATTERNS", "CN=a\\,O=b",
                "DOMIBUS_SENDER_TRUST_VALIDATION_EXPRESSIONS", "CN=a\\,O=b"));
        assertEquals(List.of("superseded [domibus.sender.trust.validation.expression]: "
                + "HARMONY_TRUST_SENDER_CERT_SUBJECT_PATTERNS governs domibus.sender.trust.validation.expressions in "
                + "Harmony 3.0.0, and the 2.x value is not carried."), report(declared));
        assertFalse(declared.refused());
        assertTrue(declared.rows().isEmpty());
    }

    @Test
    void aRenamedNameAndItsSuccessorWithTheSameValueAreCarriedOnce() {
        Evaluation evaluation = evaluate(entries("domibus.UI.title.name", "Gateway", "domibus.ui.title.name", "Gateway"), Map.of());

        assertEquals(List.of("carried [domibus.UI.title.name] as [domibus.ui.title.name].",
                "import [domibus.ui.title.name] as a stored configuration row."), report(evaluation));
        assertEquals(List.of(new ImportedRow("domibus.ui.title.name", "Gateway")), evaluation.rows());
    }

    @Test
    void aRenamedNameAndItsSuccessorWithDifferentValuesAreRefusedUntilTheSuccessorIsDeclared() {
        Map<String, String> origin = entries("domibus.UI.title.name", "Old gateway", "domibus.ui.title.name", "Gateway");

        Evaluation undeclared = evaluate(origin, Map.of());
        assertEquals(List.of("refuse [domibus.UI.title.name]: the 2.x configuration also sets its successor "
                        + "domibus.ui.title.name, with another value. Declare the environment variable DOMIBUS_UI_TITLE_NAME "
                        + "to decide the value of domibus.ui.title.name.",
                "import [domibus.ui.title.name] as a stored configuration row."), report(undeclared));
        assertTrue(undeclared.refused());

        Evaluation declared = evaluate(origin, Map.of("DOMIBUS_UI_TITLE_NAME", "Declared gateway"));
        assertEquals(List.of("superseded [domibus.UI.title.name]: DOMIBUS_UI_TITLE_NAME governs domibus.ui.title.name in "
                        + "Harmony 3.0.0, and the 2.x value is not carried.",
                "import [domibus.ui.title.name] as a stored configuration row. DOMIBUS_UI_TITLE_NAME governs this setting "
                        + "and masks the row."), report(declared));
        assertFalse(declared.refused());
        assertEquals(List.of(new ImportedRow("domibus.ui.title.name", "Gateway")), declared.rows());
    }

    // --- Values a report never prints ----------------------------------------------------------

    /** The passwords the server module types: known to Harmony 3.0.0, never printed, never a row in clear. */
    @ParameterizedTest
    @ValueSource(strings = {"domibus.datasource.password", "domibus.datasource.replica.password",
            "domibus.quartz.datasource.password", "activeMQ.JMX.password", "activeMQ.password", "activeMQ.tls.keyStorePassword"})
    void aPasswordTheServerModuleTypesIsRefusedInClearAndNeitherPrintedNorStored(String name) {
        Evaluation evaluation = evaluate(entries(name, "s3cret"), Map.of());

        assertTrue(evaluation.refused(), report(evaluation).toString());
        assertTrue(evaluation.rows().isEmpty());
        assertEquals(1, report(evaluation).size());
        assertTrue(report(evaluation).get(0).startsWith("refuse [" + name + "]"), report(evaluation).toString());
        assertFalse(report(evaluation).get(0).contains("s3cret"));
    }

    @Test
    void aBrokerPasswordInClearIsRefusedNamingTheVariableThatPublishesIt() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_BROKER_PASSWORD:activeMQ.password",
                "HARMONY_BROKER_PASSWORD", "inForce", "ACTIVEMQ_PASSWORD", "inForce");

        assertEquals("refuse [activeMQ.password]: the 2.x configuration sets a value that differs from the one Harmony "
                        + "3.0.0 runs with. Declare HARMONY_BROKER_PASSWORD to decide the value.",
                onlyLine(entries("activeMQ.password", "s3cret"), environment));
    }

    /** A URL can carry a credential: the replica and scheduler URLs are refused like the main one, with no value. */
    @ParameterizedTest
    @CsvSource({
            "domibus.datasource.replica.url,",
            "domibus.quartz.datasource.url,HARMONY_SCHEDULER_DB_URL"})
    void aUrlOfTheReplicaOrOfTheSchedulerIsRefusedWithoutEitherValue(String name, String catalogVariable) {
        Map<String, String> deploymentVariables = catalogVariable == null ? Map.of() : Map.of(name, catalogVariable);
        Deployment deployment = new Deployment(provenance(Map.of()), FACTORY, deploymentVariables, Set.of(), ORIGIN_HOME);
        String declaration = catalogVariable == null
                ? "the environment variable " + name.replace('.', '_').toUpperCase() : catalogVariable;

        List<String> lines = report(HarmonyConfigImportClassification.evaluate(
                entries(name, "jdbc:mysql://replica:3306/harmony?user=root&password=s3cret"), deployment));

        assertEquals(List.of("refuse [" + name + "]: the 2.x configuration sets a value that differs from the one Harmony "
                + "3.0.0 runs with. Declare " + declaration + " to decide the value."), lines);
    }

    /** The guard on the name acts on what a refusal prints and never on what an entry is. */
    @Test
    void aNameEndingInPasswordPrintsNoValueAndKeepsItsOwnClass() {
        Map<String, String> factory = Map.of("domibus.gateway.backend.Password", "");

        assertEquals("refuse [domibus.datasource.pool.keyPASSWORD]: the 2.x configuration sets a value that differs from the "
                        + "one Harmony 3.0.0 runs with. Declare the environment variable DOMIBUS_DATASOURCE_POOL_KEYPASSWORD "
                        + "to decide the value.",
                onlyLine(entries("domibus.datasource.pool.keyPASSWORD", "s3cret"), Map.of()));
        assertEquals(List.of(new ImportedRow("domibus.gateway.backend.Password", "plain")),
                HarmonyConfigImportClassification.evaluate(entries("domibus.gateway.backend.Password", "plain"),
                        new Deployment(provenance(Map.of()), factory, Map.of(), Set.of(), ORIGIN_HOME)).rows(),
                "an ordinary name the application does not type as a password stays an ordinary row");
    }

    @Test
    void theInstallerBrokerTransportIsReportedAsChangedByItsExactValue() {
        Map<String, String> environment = Map.of(
                HarmonyProvenance.DERIVED_INDEX, "HARMONY_BROKER_URL:activeMQ.transportConnector.uri",
                "HARMONY_BROKER_URL", "vm://localhost?create=false",
                "ACTIVEMQ_TRANSPORTCONNECTOR_URI", "vm://localhost?create=false");

        assertEquals("changed [activeMQ.transportConnector.uri]: Harmony 3.0.0 runs its embedded broker under the address "
                + "it composes itself.", onlyLine(entries("activeMQ.transportConnector.uri", "vm://localhost"), environment));
        assertEquals("refuse [activeMQ.transportConnector.uri]: the 2.x configuration sets [tcp://broker1:61616] and Harmony "
                        + "3.0.0 runs with [vm://localhost?create=false]. Declare HARMONY_BROKER_URL to decide the value.",
                onlyLine(entries("activeMQ.transportConnector.uri", "tcp://broker1:61616"), environment));
    }

    // --- The whole file ------------------------------------------------------------------------

    @Test
    void everyRefusalOfOneFileIsReportedInOnePassInNameOrder() {
        Evaluation evaluation = evaluate(entries("domibus.proxy.password", "s3cret", "activeMQ.broker.host", "broker1",
                "domibus.alert.active", "true", "domibus.datasource.maxPoolSize", "100"), Map.of("HARMONY_BROKER_HOST", "localhost"));

        assertEquals(List.of("refuse [activeMQ.broker.host]", "import [domibus.alert.active]",
                        "refuse [domibus.datasource.maxPoolSize]", "refuse [domibus.proxy.password]"),
                report(evaluation).stream().map(line -> line.substring(0, line.indexOf(']') + 1)).toList());
        assertTrue(evaluation.refused());
    }

    @Test
    void aRealDebOriginIsJudgedWholeAgainstTheEnvironmentItsUpgradeGets() throws Exception {
        Path passwordFile = tempDir.resolve("db.password");
        Files.writeString(passwordFile, "synthetic-db-password\n");
        Map<String, String> environment = sampleEnvironment("ap-2.6.2-deb.environment",
                Map.of("@DATABASE_PASSWORD_FILE@", passwordFile.toString()));
        Deployment deployment = new Deployment(provenance(environment), applicationDefaults(),
                samplePairs("ap-3.0.0.deployment-keys"),
                Set.of("HARMONY_IDENTITY_KEY_ALIAS", "HARMONY_IDENTITY_CERT_DN", "HARMONY_TLS_CERT_DN", "HARMONY_TLS_CERT_SAN"),
                "/etc/harmony-ap");

        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(sampleOrigin("ap-2.6.2-deb.origin.properties"), deployment);

        assertEquals(List.of(
                "changed [activeMQ.embedded.configurationFile]: Harmony 3.0.0 builds its broker from its own configuration "
                        + "file. The 2.x file is conserved and not applied.",
                "import [domibus.auth.unsecureLoginAllowed] as a stored configuration row.",
                "skip [domibus.database.port]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.database.schema]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.database.serverName]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.driverClassName]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.idleTimeout]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.maxLifetime]: Harmony 3.0.0 runs with the same value.",
                "refuse [domibus.datasource.maxPoolSize]: the 2.x configuration sets [100] and Harmony 3.0.0 runs with [10]. "
                        + "Declare HARMONY_DB_POOL_MAX_SIZE to decide the value.",
                "refuse [domibus.datasource.minimumIdle]: the 2.x configuration sets [5] and Harmony 3.0.0 runs with [10]. "
                        + "Declare HARMONY_DB_POOL_MIN_SIZE to decide the value.",
                "skip [domibus.datasource.password]: Harmony 3.0.0 runs with the same value.",
                "changed [domibus.datasource.url]: Harmony 3.0.0 composes the database URL from its own settings.",
                "refuse [database TLS posture]: the 2.x configuration sets [disabled] and Harmony 3.0.0 runs with "
                        + "[verify-full]. Declare HARMONY_DB_TLS_MODE to decide the value.",
                "skip [domibus.datasource.user]: Harmony 3.0.0 runs with the same value.",
                "import [domibus.dynamicdiscovery.useDynamicDiscovery] as a stored configuration row.",
                "changed [" + JPA + "hibernate.connection.driver_class]: Harmony 3.0.0 sets this itself.",
                "changed [" + JPA + "hibernate.dialect]: Harmony 3.0.0 sets this itself.",
                "changed [" + JPA + "hibernate.id.new_generator_mappings]: Harmony 3.0.0 sets this itself.",
                "import [domibus.passwordPolicy.defaultUser.create] as a stored configuration row.",
                "import [domibus.payload.decompression.validation.active] as a stored configuration row.",
                "skip [domibus.security.key.private.alias]: Harmony 3.0.0 runs with the same value.",
                "custody [domibus.security.key.private.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "custody [domibus.security.keystore.location]: the migration places this file where Harmony 3.0.0 reads it.",
                "custody [domibus.security.keystore.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "skip [domibus.security.keystore.type]: Harmony 3.0.0 runs with the same value.",
                "custody [domibus.security.truststore.location]: the migration places this file where Harmony 3.0.0 reads it.",
                "custody [domibus.security.truststore.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "skip [domibus.security.truststore.type]: Harmony 3.0.0 runs with the same value.",
                "import [domibus.sendMessage.messageIdPattern] as a stored configuration row.",
                "import [domibus.smlzone] as a stored configuration row."), report(evaluation));
        assertTrue(report(evaluation).stream().noneMatch(line -> line.contains("synthetic")));
    }

    @Test
    void aRealDockerOriginIsJudgedWholeAgainstTheEnvironmentItsVariablesGive() throws Exception {
        Deployment deployment = new Deployment(provenance(sampleEnvironment("ap-2.6.2-docker.environment", Map.of())),
                applicationDefaults(), samplePairs("ap-3.0.0.deployment-keys"), Set.of(), "/var/opt/harmony-ap/etc");

        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(sampleOrigin("ap-2.6.2-docker.origin.properties"), deployment);

        assertEquals(List.of(
                "skip [activeMQ.JMXURL]: Harmony 3.0.0 runs with the same value.",
                "skip [activeMQ.brokerName]: Harmony 3.0.0 runs with the same value.",
                "changed [activeMQ.embedded.configurationFile]: Harmony 3.0.0 builds its broker from its own configuration "
                        + "file. The 2.x file is conserved and not applied.",
                "changed [activeMQ.transportConnector.uri]: Harmony 3.0.0 runs its embedded broker under the address it "
                        + "composes itself.",
                "import [domibus.auth.unsecureLoginAllowed] as a stored configuration row.",
                "skip [domibus.database.port]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.database.schema]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.database.serverName]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.driverClassName]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.idleTimeout]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.datasource.maxLifetime]: Harmony 3.0.0 runs with the same value.",
                "refuse [domibus.datasource.maxPoolSize]: the 2.x configuration sets [100] and Harmony 3.0.0 runs with [10]. "
                        + "Declare HARMONY_DB_POOL_MAX_SIZE to decide the value.",
                "refuse [domibus.datasource.minimumIdle]: the 2.x configuration sets [5] and Harmony 3.0.0 runs with [10]. "
                        + "Declare HARMONY_DB_POOL_MIN_SIZE to decide the value.",
                "skip [domibus.datasource.password]: Harmony 3.0.0 runs with the same value.",
                "changed [domibus.datasource.url]: Harmony 3.0.0 composes the database URL from its own settings.",
                "refuse [database TLS posture]: the 2.x configuration sets [preferred] and Harmony 3.0.0 runs with "
                        + "[verify-full]. Declare HARMONY_DB_TLS_MODE to decide the value.",
                "skip [domibus.datasource.user]: Harmony 3.0.0 runs with the same value.",
                "skip [domibus.deployment.clustered]: Harmony 3.0.0 runs with the same value.",
                "import [domibus.dynamicdiscovery.useDynamicDiscovery] as a stored configuration row.",
                "changed [" + JPA + "hibernate.connection.driver_class]: Harmony 3.0.0 sets this itself.",
                "changed [" + JPA + "hibernate.dialect]: Harmony 3.0.0 sets this itself.",
                "changed [" + JPA + "hibernate.id.new_generator_mappings]: Harmony 3.0.0 sets this itself.",
                "import [domibus.passwordPolicy.defaultUser.create] as a stored configuration row.",
                "import [domibus.payload.decompression.validation.active] as a stored configuration row.",
                "skip [domibus.security.key.private.alias]: Harmony 3.0.0 runs with the same value.",
                "custody [domibus.security.key.private.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "custody [domibus.security.keystore.location]: the migration places this file where Harmony 3.0.0 reads it.",
                "custody [domibus.security.keystore.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "skip [domibus.security.keystore.type]: Harmony 3.0.0 runs with the same value.",
                "custody [domibus.security.truststore.location]: the migration places this file where Harmony 3.0.0 reads it.",
                "custody [domibus.security.truststore.password]: the migration hands this password over to Harmony 3.0.0 itself.",
                "skip [domibus.security.truststore.type]: Harmony 3.0.0 runs with the same value.",
                "import [domibus.sendMessage.messageIdPattern] as a stored configuration row.",
                "import [domibus.smlzone] as a stored configuration row."), report(evaluation));
        assertTrue(report(evaluation).stream().noneMatch(line -> line.contains("synthetic")));
    }

    /**
     * A native Domibus configuration, with no line a Harmony 2.x installer wrote: every entry still
     * takes an outcome.
     */
    @Test
    void aNativeDomibusConfigurationIsJudgedWithoutAnyHarmonyLine() throws Exception {
        Deployment deployment = new Deployment(
                provenance(Map.of("HARMONY_DB_HOST", "localhost", "HARMONY_BROKER_HOST", "localhost")),
                applicationDefaults(), samplePairs("ap-3.0.0.deployment-keys"), Set.of(), ORIGIN_HOME);
        Map<String, String> origin = entries(
                "domibus.security.keystore.location", "${domibus.config.location}/keystores/gateway_keystore.p12",
                "domibus.security.keystore.password", "test123",
                "domibus.database.serverName", "localhost",
                "domibus.datasource.url", PLACEHOLDER_BASE + "?useSSL=false&useLegacyDatetimeCode=false&serverTimezone=UTC",
                JPA + "hibernate.dialect", "org.hibernate.dialect.MySQL8Dialect",
                "activeMQ.broker.host", "localhost",
                "activeMQ.embedded.configurationFile", "file:///${domibus.config.location}/internal/activemq.xml",
                "domibus.msh.messageid.suffix", "domibus.eu",
                "domibus.UI.title.name", "Domibus");

        Evaluation evaluation = HarmonyConfigImportClassification.evaluate(origin, deployment);

        assertEquals(List.of("skip [activeMQ.broker.host]", "changed [activeMQ.embedded.configurationFile]",
                        "carried [domibus.UI.title.name]", "import [domibus.ui.title.name]", "skip [domibus.database.serverName]",
                        "refuse [domibus.datasource.url]", "changed [" + JPA + "hibernate.dialect]",
                        "import [domibus.msh.messageid.suffix]", "custody [domibus.security.keystore.location]",
                        "custody [domibus.security.keystore.password]"),
                report(evaluation).stream().map(line -> line.substring(0, line.indexOf(']') + 1)).toList());
    }

    private static InputStream sample(String name) {
        return HarmonyConfigImportClassificationTest.class.getResourceAsStream("/harmony-config-import/" + name);
    }

    private static Map<String, String> sampleOrigin(String name) throws Exception {
        return HarmonyConfigImport.readProperties(
                Paths.get(HarmonyConfigImportClassificationTest.class.getResource("/harmony-config-import/" + name).toURI()));
    }

    private static List<String> sampleLines(String name) throws IOException {
        try (InputStream in = sample(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
        }
    }

    private static Map<String, String> samplePairs(String name) throws IOException {
        Map<String, String> pairs = new HashMap<>();
        for (String line : sampleLines(name)) {
            int separator = line.indexOf('=');
            pairs.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return pairs;
    }

    private static Map<String, String> sampleEnvironment(String name, Map<String, String> substitutions) throws IOException {
        Map<String, String> environment = new HashMap<>();
        samplePairs(name).forEach((key, value) -> environment.put(key, substitutions.getOrDefault(value, value)));
        return environment;
    }

    /** The application's own default bag, the one the tool loads from its classpath. */
    private static Map<String, String> applicationDefaults() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = HarmonyConfigImportClassificationTest.class.getResourceAsStream("/config/domibus-default.properties")) {
            properties.load(in);
        }
        Map<String, String> defaults = new HashMap<>();
        properties.stringPropertyNames().forEach(name -> defaults.put(name, properties.getProperty(name)));
        return defaults;
    }
}
