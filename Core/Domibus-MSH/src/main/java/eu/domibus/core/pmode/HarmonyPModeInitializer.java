package eu.domibus.core.pmode;

import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.api.pmode.PModeInitializer;
import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.XmlProcessingException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Applies the PMode file a deployment declares at start, so the messaging configuration travels
 * with the deployment instead of being uploaded by hand on every new node.
 *
 * <p>The file is the deployment's standing declaration. Every start compares its content with the
 * active configuration byte for byte: equal content is skipped, and different content is applied
 * through the native upload, in a transaction of the start's own, with the version it replaces
 * named in the log. A version created through the administration console therefore lasts until
 * the next start while the file stays declared, and withdrawing the file hands the configuration
 * to the console for good, since nothing here supplies a sample configuration.
 *
 * <p>A file rejected before any write (not well formed, not schema compliant, or failing the PMode
 * validation) never blocks the start and never touches the configuration in place: the console
 * stays available and the file is applied again at the next start once corrected. A failure after
 * the write began leaves the outcome of that transaction unknown here, so the committed
 * configuration is reloaded in a new transaction and named, or the start is refused when no
 * coherent configuration can be re-established.
 *
 * <p>This component takes the place of the initializer that uploads the sample configuration
 * shipped inside the application, which therefore never reaches a node: an unconfigured node must
 * not look configured. The file serves single tenancy deployments only. Under multitenancy it is
 * reported and not applied, every domain's configuration being managed through the console.
 */
@Service
@Primary
public class HarmonyPModeInitializer implements PModeInitializer {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyPModeInitializer.class);

    /** Environment variable holding the path of the PMode file to apply. */
    static final String PMODE_FILE_VARIABLE = "HARMONY_PMODE_CONFIG_PATH";

    /** Description carried by every version applied from the file, visible in the console archive. */
    static final String FILE_CHANNEL_DESCRIPTION = "Operator PMode file, uploaded automatically at start";

    private static final String APPLIED_ISSUE =
            "The PMode file [{}] was applied with a validation issue of level [{}]: [{}]";

    private static final String REJECTED_ISSUE =
            "The PMode file [{}] was rejected with a validation issue of level [{}]: [{}]";

    private final PModeProvider pModeProvider;
    private final DomibusConfigurationService domibusConfigurationService;
    private final AuthUtils authUtils;
    private final TransactionTemplate ownTransaction;
    private final Map<String, String> environment;

    @Autowired
    public HarmonyPModeInitializer(PModeProvider pModeProvider,
                                   DomibusConfigurationService domibusConfigurationService,
                                   AuthUtils authUtils,
                                   PlatformTransactionManager transactionManager) {
        this(pModeProvider, domibusConfigurationService, authUtils, transactionManager, System.getenv());
    }

    /** The environment arrives as a map so a test drives the same code the boot runs. */
    HarmonyPModeInitializer(PModeProvider pModeProvider,
                            DomibusConfigurationService domibusConfigurationService,
                            AuthUtils authUtils,
                            PlatformTransactionManager transactionManager,
                            Map<String, String> environment) {
        this.pModeProvider = pModeProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.authUtils = authUtils;
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.environment = environment;
    }

    @Override
    public void initializePModeIfNotPresent() {
        String configuredPath = environment.get(PMODE_FILE_VARIABLE);
        if (domibusConfigurationService.isMultiTenantAware()) {
            if (StringUtils.isNotBlank(configuredPath) && Files.isRegularFile(Paths.get(configuredPath))) {
                LOG.warn("The PMode file [{}] is declared but not applied: the startup PMode channel does not run under multitenancy.",
                        configuredPath);
            }
            LOG.info("Skipping the PMode file: it serves single tenancy deployments only.");
            return;
        }
        if (StringUtils.isBlank(configuredPath)) {
            LOG.info("No PMode file is configured. The PMode configuration is managed through the administration console");
            return;
        }

        Path pmodeFile;
        byte[] fileContent;
        PModeArchiveInfo activeVersion;
        try {
            pmodeFile = Paths.get(configuredPath);
            if (!Files.isRegularFile(pmodeFile)) {
                LOG.info("No PMode file at [{}]. The PMode configuration is managed through the administration console", configuredPath);
                return;
            }
            fileContent = Files.readAllBytes(pmodeFile);
            activeVersion = pModeProvider.getCurrentPmode();
            if (activeVersion != null && carriesContent(activeVersion, fileContent)) {
                LOG.debug("The active PMode configuration is already the content of [{}]", pmodeFile);
                return;
            }
        } catch (Exception failure) {
            // nothing has been uploaded yet, so the configuration in place is exactly what it was
            LOG.warn("Could not apply the PMode file [{}]. The configuration in place is unchanged, the file is applied again at the next start, and the administration console remains available",
                    configuredPath, failure);
            return;
        }
        applyFile(pmodeFile, fileContent, activeVersion);
    }

    /**
     * Uploads the file in a transaction of the start's own, so its outcome never reaches a
     * transaction the caller may hold, and classifies what the upload threw by its type: the parser
     * and the validator reject before the write, anything else failed after the write began.
     */
    private void applyFile(Path pmodeFile, byte[] fileContent, PModeArchiveInfo activeVersion) {
        List<ValidationIssue> issues;
        try {
            issues = ownTransaction.execute(status -> upload(fileContent));
        } catch (XmlProcessingException | PModeValidationException rejection) {
            LOG.warn("The PMode file [{}] was rejected before any change: {}. The configuration in place is unchanged, the administration console remains available, and the file is applied again at the next start once it is corrected",
                    pmodeFile, rejection.getMessage());
            if (rejection instanceof PModeValidationException validation) {
                logIssues(REJECTED_ISSUE, pmodeFile, validation.getIssues());
            }
            return;
        } catch (RuntimeException failure) {
            LOG.warn("The PMode file [{}] failed after the write began: {}. Whether its transaction committed is not inferred here, and the committed configuration is being reloaded",
                    pmodeFile, failure.getMessage(), failure);
            reloadCommittedConfiguration(pmodeFile);
            return;
        }
        LOG.info("Applied the PMode file [{}]", pmodeFile);
        logIssues(APPLIED_ISSUE, pmodeFile, issues);
        if (activeVersion != null) {
            LOG.info("PMode takeover: the file [{}] replaces the configuration version [{}] of [{}] with description [{}]",
                    pmodeFile, activeVersion.getId(), activeVersion.getConfigurationDate(), activeVersion.getDescription());
        }
    }

    /** Uploads under the administrator context the update requires, the way every internal caller does. */
    private List<ValidationIssue> upload(byte[] fileContent) {
        return authUtils.runFunctionWithDomibusSecurityContext(
                () -> pModeProvider.updatePModes(fileContent, FILE_CHANNEL_DESCRIPTION), AuthRole.ROLE_AP_ADMIN, true);
    }

    /**
     * The failed upload's transaction has ended, with an outcome this code does not infer. The
     * committed configuration is read and loaded again in a transaction of its own, so the node
     * serves what the database holds whatever the in-memory configuration received before the
     * failure. A reload that fails leaves no coherent configuration to serve, and the start refuses.
     */
    private void reloadCommittedConfiguration(Path pmodeFile) {
        PModeArchiveInfo committedVersion;
        try {
            committedVersion = ownTransaction.execute(status -> refreshFromCommittedState());
        } catch (RuntimeException reloadFailure) {
            throw new HarmonyPModeRecoveryException(String.format(
                    "The committed PMode configuration could not be reloaded after the PMode file [%s] failed, so this node cannot establish a coherent configuration and refuses to start",
                    pmodeFile), reloadFailure);
        }
        if (committedVersion == null) {
            LOG.info("No committed PMode configuration to reload: none is active, and the PMode configuration is managed through the administration console");
            return;
        }
        LOG.info("Reloaded the committed PMode configuration: version [{}] of [{}] with description [{}] is active",
                committedVersion.getId(), committedVersion.getConfigurationDate(), committedVersion.getDescription());
    }

    /**
     * The version now committed, or null when none is. The provider is refreshed either way: with
     * nothing committed the refresh still discards whatever the failed upload had loaded before it
     * reports that no configuration exists, which is the one outcome expected in that case.
     */
    private PModeArchiveInfo refreshFromCommittedState() {
        PModeArchiveInfo committedVersion = pModeProvider.getCurrentPmode();
        if (committedVersion != null) {
            pModeProvider.refresh();
            return committedVersion;
        }
        try {
            pModeProvider.refresh();
        } catch (ConfigurationException noConfiguration) {
            LOG.debug("The reload found no committed PMode configuration", noConfiguration);
        }
        return null;
    }

    private static void logIssues(String sentence, Path pmodeFile, List<ValidationIssue> issues) {
        if (issues == null) {
            return;
        }
        for (ValidationIssue issue : issues) {
            LOG.warn(sentence, pmodeFile, issue.getLevel(), issue.getMessage());
        }
    }

    private boolean carriesContent(PModeArchiveInfo version, byte[] content) {
        return Arrays.equals(pModeProvider.getPModeFile(version.getId()), content);
    }
}
