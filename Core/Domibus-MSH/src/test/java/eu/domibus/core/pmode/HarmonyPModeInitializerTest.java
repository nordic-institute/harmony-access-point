package eu.domibus.core.pmode;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.pmode.PModeArchiveInfo;
import eu.domibus.api.pmode.PModeException;
import eu.domibus.api.pmode.PModeValidationException;
import eu.domibus.api.pmode.ValidationIssue;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.security.functions.AuthenticatedFunction;
import eu.domibus.core.exception.ConfigurationException;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.messaging.XmlProcessingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static eu.domibus.HarmonyLogAssertions.assertLogged;
import static eu.domibus.HarmonyLogAssertions.assertNotLogged;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyPModeInitializerTest {

    private static final String FILE_CONTENT = "<configuration>operator</configuration>";
    private static final String OTHER_CONTENT = "<configuration>changed in the console</configuration>";

    private static final long ACTIVE_VERSION_ID = 71L;

    @Mock
    PModeProvider pModeProvider;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    AuthUtils authUtils;

    @Mock
    PlatformTransactionManager transactionManager;

    @TempDir
    Path deploymentDirectory;

    private ListAppender<ILoggingEvent> emittedLog;

    @BeforeEach
    void captureTheComponentLog() {
        emittedLog = new ListAppender<>();
        emittedLog.start();
        componentLogger().addAppender(emittedLog);
    }

    @AfterEach
    void releaseTheComponentLog() {
        componentLogger().detachAppender(emittedLog);
    }

    @Test
    void multiTenantDeploymentIgnoresAPresentFileAndSaysSo() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(true);
        Path pmodeFile = pmodeFile(FILE_CONTENT);

        initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, pmodeFile.toString()))
                .initializePModeIfNotPresent();

        verifyNoInteractions(pModeProvider, authUtils, transactionManager);
        assertLogged(emittedLog, Level.INFO, "Skipping the PMode file: it serves single tenancy deployments only.");
        assertLogged(emittedLog, Level.WARN, "The PMode file [" + pmodeFile + "] is declared but not applied");
    }

    @Test
    void multiTenantDeploymentWarnsOnlyAboutAPresentFile() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(true);
        Path missing = deploymentDirectory.resolve("absent.xml");

        initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, missing.toString()))
                .initializePModeIfNotPresent();

        assertLogged(emittedLog, Level.INFO, "Skipping the PMode file: it serves single tenancy deployments only.");
        assertNotLogged(emittedLog, "declared but not applied");
    }

    @Test
    void noConfiguredPathUploadsNothing() {
        singleTenancy();

        initializer(Map.of()).initializePModeIfNotPresent();

        verifyNoInteractions(pModeProvider, authUtils, transactionManager);
    }

    @Test
    void absentFileUploadsNothing() {
        singleTenancy();
        Path missing = deploymentDirectory.resolve("absent.xml");

        initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, missing.toString()))
                .initializePModeIfNotPresent();

        verifyNoInteractions(pModeProvider, authUtils, transactionManager);
    }

    @Test
    void freshNodeAppliesTheFileInATransactionOfItsOwn() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        when(pModeProvider.getCurrentPmode()).thenReturn(null);

        applyFile(FILE_CONTENT);

        verify(pModeProvider).updatePModes(eq(bytes(FILE_CONTENT)),
                eq(HarmonyPModeInitializer.FILE_CHANNEL_DESCRIPTION));
        verify(authUtils).runFunctionWithDomibusSecurityContext(any(), eq(AuthRole.ROLE_AP_ADMIN), eq(true));
        InOrder transaction = inOrder(transactionManager, pModeProvider);
        transaction.verify(transactionManager).getTransaction(any());
        transaction.verify(pModeProvider).updatePModes(any(), any());
        transaction.verify(transactionManager).commit(any());
        assertEveryTransactionIsItsOwn(1);
        assertNoTakeoverReported();
    }

    @Test
    void activeConfigurationEqualToTheFileUploadsNothing() {
        singleTenancy();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), FILE_CONTENT);

        applyFile(FILE_CONTENT);

        verifyNothingWasUploaded();
        verifyNoInteractions(transactionManager);
    }

    @Test
    void aConsoleEditIsReplacedByTheUnchangedFile() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);

        applyFile(FILE_CONTENT);

        verify(pModeProvider).updatePModes(eq(bytes(FILE_CONTENT)),
                eq(HarmonyPModeInitializer.FILE_CHANNEL_DESCRIPTION));
        verify(pModeProvider, never()).getRawConfigurationList();
    }

    @Test
    void theTakeoverNamesTheReplacedVersionWithoutAnAuthor() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.INFO, "PMode takeover");
        assertLogged(emittedLog, Level.INFO, "version [71] of [");
        assertLogged(emittedLog, Level.INFO, "with description [manual upload]");
        assertNotLogged(emittedLog, "by [");
    }

    @Test
    void validationIssuesOfAnAppliedFileAreReported() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        when(pModeProvider.getCurrentPmode()).thenReturn(null);
        when(pModeProvider.updatePModes(any(), any()))
                .thenReturn(List.of(new ValidationIssue("Party red_gw is not used", ValidationIssue.Level.WARNING)));

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.WARN, "was applied with a validation issue of level [WARNING]: [Party red_gw is not used]");
    }

    @Test
    void aRejectedFileLeavesEverythingUnchangedAndWarns() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);
        when(pModeProvider.updatePModes(any(), any()))
                .thenThrow(new XmlProcessingException("Error unmarshalling the PMode: null"));

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.WARN, "was rejected before any change: Error unmarshalling the PMode: null");
        verify(transactionManager).getTransaction(any());
        verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
        verify(pModeProvider, never()).refresh();
        assertNotLogged(emittedLog, "Applied the PMode file");
        assertNoTakeoverReported();
    }

    @Test
    void aValidationRejectionReportsItsIssues() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);
        when(pModeProvider.updatePModes(any(), any())).thenThrow(new PModeValidationException(List.of(
                new ValidationIssue("Party red_gw is not used", ValidationIssue.Level.WARNING),
                new ValidationIssue("Leg testLeg has no security policy", ValidationIssue.Level.WARNING))));

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.WARN, "was rejected before any change: [DOM_003]:PMode validation failed");
        assertLogged(emittedLog, Level.WARN, "was rejected with a validation issue of level [WARNING]: [Party red_gw is not used]");
        assertLogged(emittedLog, Level.WARN, "was rejected with a validation issue of level [WARNING]: [Leg testLeg has no security policy]");
        verify(pModeProvider, never()).refresh();
    }

    @Test
    void aFailureAfterTheWriteReloadsTheCommittedConfiguration() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);
        when(pModeProvider.updatePModes(any(), any()))
                .thenThrow(new PModeException(DomibusCoreErrorCode.DOM_001, "Could not update pMode"));

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.WARN, "failed after the write began: [DOM_001]:Could not update pMode");
        InOrder recovery = inOrder(transactionManager, pModeProvider);
        recovery.verify(transactionManager).rollback(any());
        recovery.verify(transactionManager).getTransaction(any());
        recovery.verify(pModeProvider).getCurrentPmode();
        recovery.verify(pModeProvider).refresh();
        recovery.verify(transactionManager).commit(any());
        assertEveryTransactionIsItsOwn(2);
        assertLogged(emittedLog, Level.INFO, "Reloaded the committed PMode configuration: version [71] of [");
        assertLogged(emittedLog, Level.INFO, "with description [manual upload] is active");
    }

    @Test
    void aFailureAfterTheWriteOnAFirstStartReportsNoConfiguration() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        when(pModeProvider.getCurrentPmode()).thenReturn(null);
        when(pModeProvider.updatePModes(any(), any()))
                .thenThrow(new PModeException(DomibusCoreErrorCode.DOM_001, "Could not update pMode"));
        doThrow(new ConfigurationException("Could not load the pMode. Please ensure there is a pMode uploaded."))
                .when(pModeProvider).refresh();

        assertDoesNotThrow(() -> applyFile(FILE_CONTENT));

        InOrder recovery = inOrder(transactionManager, pModeProvider);
        recovery.verify(transactionManager).rollback(any());
        recovery.verify(transactionManager).getTransaction(any());
        recovery.verify(pModeProvider).getCurrentPmode();
        recovery.verify(pModeProvider).refresh();
        recovery.verify(transactionManager).commit(any());
        assertLogged(emittedLog, Level.INFO, "No committed PMode configuration to reload: none is active");
        assertNotLogged(emittedLog, "Reloaded the committed PMode configuration");
    }

    @Test
    void aReloadFailureRefusesTheStart() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        activeVersionIs(version(ACTIVE_VERSION_ID, "admin", "manual upload"), OTHER_CONTENT);
        when(pModeProvider.updatePModes(any(), any()))
                .thenThrow(new PModeException(DomibusCoreErrorCode.DOM_001, "Could not update pMode"));
        ConfigurationException reloadFailure = new ConfigurationException(
                "tc1Process does not contain self party red_gw as an initiator party.");
        doThrow(reloadFailure).when(pModeProvider).refresh();
        Path pmodeFile = pmodeFile(FILE_CONTENT);

        HarmonyPModeRecoveryException refusal = assertThrows(HarmonyPModeRecoveryException.class,
                () -> initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, pmodeFile.toString()))
                        .initializePModeIfNotPresent());

        assertTrue(refusal.getMessage().contains("refuses to start"), refusal.getMessage());
        assertTrue(refusal.getMessage().contains(pmodeFile.toString()), refusal.getMessage());
        assertSame(reloadFailure, refusal.getCause());
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void aFirstStartReloadFailureOtherThanAnEmptyConfigurationRefusesTheStart() {
        singleTenancy();
        uploadRunsInTheSecurityContext();
        transactionsAreGranted();
        when(pModeProvider.getCurrentPmode()).thenReturn(null);
        when(pModeProvider.updatePModes(any(), any()))
                .thenThrow(new PModeException(DomibusCoreErrorCode.DOM_001, "Could not update pMode"));
        IllegalStateException reloadFailure = new IllegalStateException("the pull process cache could not be built");
        doThrow(reloadFailure).when(pModeProvider).refresh();
        Path pmodeFile = pmodeFile(FILE_CONTENT);

        HarmonyPModeRecoveryException refusal = assertThrows(HarmonyPModeRecoveryException.class,
                () -> initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, pmodeFile.toString()))
                        .initializePModeIfNotPresent());

        assertSame(reloadFailure, refusal.getCause());
        assertNotLogged(emittedLog, "No committed PMode configuration to reload");
    }

    @Test
    void aFailureBeforeTheUploadLeavesEverythingUnchanged() {
        singleTenancy();
        when(pModeProvider.getCurrentPmode()).thenThrow(new IllegalStateException("database is gone"));

        applyFile(FILE_CONTENT);

        assertLogged(emittedLog, Level.WARN, "Could not apply the PMode file");
        verify(pModeProvider, never()).updatePModes(any(), any());
        verify(pModeProvider, never()).refresh();
        verifyNoInteractions(authUtils, transactionManager);
    }

    private void singleTenancy() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(false);
    }

    private void activeVersionIs(PModeArchiveInfo activeVersion, String activeContent) {
        when(pModeProvider.getCurrentPmode()).thenReturn(activeVersion);
        when(pModeProvider.getPModeFile(activeVersion.getId())).thenReturn(bytes(activeContent));
    }

    /** Runs the update the way the security context wrapper does, so the upload itself is exercised. */
    private void uploadRunsInTheSecurityContext() {
        when(authUtils.runFunctionWithDomibusSecurityContext(any(), eq(AuthRole.ROLE_AP_ADMIN), eq(true)))
                .thenAnswer(invocation -> ((AuthenticatedFunction<?>) invocation.getArgument(0)).invoke());
    }

    /** Every transaction the initializer asks for is opened, so commit and rollback receive a real status. */
    private void transactionsAreGranted() {
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    /** A transaction joined to the caller's would carry its outcome into the bootstrap phase. */
    private void assertEveryTransactionIsItsOwn(int expectedTransactions) {
        ArgumentCaptor<TransactionDefinition> definitions = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager, times(expectedTransactions)).getTransaction(definitions.capture());
        for (TransactionDefinition definition : definitions.getAllValues()) {
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, definition.getPropagationBehavior());
        }
    }

    private void applyFile(String content) {
        initializer(Map.of(HarmonyPModeInitializer.PMODE_FILE_VARIABLE, pmodeFile(content).toString()))
                .initializePModeIfNotPresent();
    }

    private HarmonyPModeInitializer initializer(Map<String, String> environment) {
        return new HarmonyPModeInitializer(pModeProvider, domibusConfigurationService, authUtils,
                transactionManager, environment);
    }

    private Path pmodeFile(String content) {
        Path pmodeFile = deploymentDirectory.resolve("pmode.xml");
        try {
            Files.writeString(pmodeFile, content, StandardCharsets.UTF_8);
        } catch (IOException writeFailure) {
            throw new UncheckedIOException(writeFailure);
        }
        return pmodeFile;
    }

    private static PModeArchiveInfo version(long id, String username, String description) {
        return new PModeArchiveInfo(id, new Date(), username, description);
    }

    private static byte[] bytes(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private void verifyNothingWasUploaded() {
        verify(pModeProvider, never()).updatePModes(any(), any());
        verifyNoInteractions(authUtils);
    }

    private void assertNoTakeoverReported() {
        assertNotLogged(emittedLog, "PMode takeover");
    }

    private static Logger componentLogger() {
        return (Logger) LoggerFactory.getLogger(HarmonyPModeInitializer.class);
    }
}
