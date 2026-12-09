package eu.domibus.core.user.ui;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.UserDomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.api.user.UserState;
import eu.domibus.core.multitenancy.DomibusDomainException;
import eu.domibus.core.user.UserPersistenceService;
import eu.domibus.core.user.ui.security.ConsoleUserSecurityPolicyManager;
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static eu.domibus.HarmonyLogAssertions.assertLogged;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyInitialAdminAccountTest {

    private static final String OPERATOR_PASSWORD = "operator-chosen-password";
    private static final String PRESET_PASSWORD = "installer-collected-password";
    private static final String CHOSEN_NAME = "harmony";
    private static final long RETIRED_ID = 880533844885430976L;

    @Mock
    UserDao userDao;

    @Mock
    UserPersistenceService userPersistenceService;

    @Mock
    DomibusPropertyProvider domibusPropertyProvider;

    @Mock
    DomibusConfigurationService domibusConfigurationService;

    @Mock
    ConsoleUserSecurityPolicyManager securityPolicyManager;

    @Mock
    UserDomainService userDomainService;

    @Mock
    DomainService domainService;

    @TempDir
    Path installation;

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
    void theOperatorVariableWinsOverThePresetFile() {
        creationApplies();
        singleTenancy();
        theCreatedAccountIsLoadedBack();
        writePreset(PRESET_PASSWORD);

        account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE, OPERATOR_PASSWORD)).provision();

        assertEquals(OPERATOR_PASSWORD, createdAccount().getPassword());
        assertFalse(Files.exists(presetFile()), "the preset answers one installation and must not survive it");
    }

    @Test
    void theOperatorPasswordIsReadFromTheFileItsCompanionNames() {
        creationApplies();
        singleTenancy();
        theCreatedAccountIsLoadedBack();
        Path delivered = writeFile(installation.resolve("mounted").resolve("admin"), OPERATOR_PASSWORD + "\n");

        account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE + "_FILE", delivered.toString()))
                .provision();

        assertEquals(OPERATOR_PASSWORD, createdAccount().getPassword());
    }

    @Test
    void thePresetFileIsUsedWhenNoVariableCarriesThePassword() {
        creationApplies();
        singleTenancy();
        theCreatedAccountIsLoadedBack();
        writePreset(PRESET_PASSWORD);

        account(environment()).provision();

        assertEquals(PRESET_PASSWORD, createdAccount().getPassword());
        assertFalse(Files.exists(presetFile()), "a consumed preset is removed");
    }

    @Test
    void aPresetWrittenByAShellKeepsEverythingButItsLineTerminator() {
        creationApplies();
        singleTenancy();
        theCreatedAccountIsLoadedBack();
        writePreset("password ending in a space \r\n");

        account(environment()).provision();

        assertEquals("password ending in a space ", createdAccount().getPassword());
    }

    @Test
    void thePresetIsRemovedEvenWhenNoAccountIsCreated() {
        creationApplies();
        singleTenancy();
        administratorsWithRole(AuthRole.ROLE_ADMIN, activeAdministrator());
        writePreset(PRESET_PASSWORD);

        account(environment()).provision();

        assertFalse(Files.exists(presetFile()), "the answer is consumed by the start that finds it, used or not");
        verifyNoInteractions(userPersistenceService);
    }

    @Test
    void noSuppliedPasswordGeneratesOneAndDeliversItToTheOperator() throws IOException {
        creationApplies();
        singleTenancy();

        account(environmentWith(HarmonyInitialAdminAccount.USERNAME_VARIABLE, CHOSEN_NAME)).provision();

        String delivered = Files.readString(credentialsFile(), StandardCharsets.UTF_8);
        assertEquals(HarmonyInitialAdminAccount.CREDENTIALS_TITLE + System.lineSeparator()
                + System.lineSeparator()
                + "Username: " + CHOSEN_NAME + System.lineSeparator()
                + "Password: " + createdAccount().getPassword() + System.lineSeparator(), delivered);
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(credentialsFile())));
        assertLogged(emittedLog, Level.INFO, "Credentials saved to " + credentialsFile());
    }

    @Test
    void theGeneratedPasswordNeverReachesTheLog() {
        creationApplies();
        singleTenancy();

        account(environment()).provision();

        String generated = createdAccount().getPassword();
        boolean disclosed = emittedLog.list.stream()
                .anyMatch(event -> event.getFormattedMessage().contains(generated));
        assertFalse(disclosed, "the generated password must exist only in the account and its delivery file");
    }

    @Test
    void noSuppliedPasswordReachesTheLogEither() {
        creationApplies();
        singleTenancy();
        theCreatedAccountIsLoadedBack();
        writePreset(PRESET_PASSWORD);

        account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE, OPERATOR_PASSWORD)).provision();

        boolean disclosed = emittedLog.list.stream()
                .anyMatch(event -> event.getFormattedMessage().contains(OPERATOR_PASSWORD)
                        || event.getFormattedMessage().contains(PRESET_PASSWORD));
        assertFalse(disclosed, "an operator-supplied password must never reach the log on any channel");
    }

    @Test
    void anUnreadablePresetStopsTheStartInsteadOfBeingIgnored() throws IOException {
        writePreset(PRESET_PASSWORD);
        Files.setPosixFilePermissions(presetFile(), PosixFilePermissions.fromString("---------"));

        assertThrows(UserManagementException.class, () -> account(environment()).provision());

        verifyNoInteractions(userDao, userPersistenceService);
    }

    @Test
    void theCredentialsAreDeliveredBeforeTheAccountExists() {
        creationApplies();
        singleTenancy();
        doAnswer(invocation -> {
            assertTrue(Files.exists(credentialsFile()),
                    "an account whose password was never written anywhere is unusable");
            return null;
        }).when(userPersistenceService).updateUsers(any());

        account(environment()).provision();

        verify(userPersistenceService).updateUsers(any());
    }

    @Test
    void aGeneratedPasswordIsInsertedAsTheAccountsOwn() {
        creationApplies();
        singleTenancy();

        account(environment()).provision();

        assertFalse(createdAccount().hasDefaultPassword(), "a generated password follows the policy already");
        verify(userDao, never()).update(any(User.class));
    }

    @Test
    void aSuppliedPasswordIsInsertedExemptAndThenTakenAsChosen() {
        creationApplies();
        singleTenancy();
        User stored = theCreatedAccountIsLoadedBack();

        account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE, OPERATOR_PASSWORD)).provision();

        assertTrue(createdAccount().hasDefaultPassword(), "the insert path skips complexity for a password nobody chose");
        verify(userDao).update(stored);
        assertFalse(stored.hasDefaultPassword(), "the operator chose it, so nothing is asked to change at the first login");
    }

    @Test
    void anActiveAdministratorNeedsNoInitialAccount() {
        creationApplies();
        singleTenancy();
        administratorsWithRole(AuthRole.ROLE_ADMIN, activeAdministrator());

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService);
    }

    @Test
    void administratorsThatCannotLogInDoNotCount() {
        creationApplies();
        singleTenancy();
        administratorsWithRole(AuthRole.ROLE_ADMIN, deletedAdministrator(), deactivatedAdministrator());

        account(environment()).provision();

        assertEquals("admin", createdAccount().getUserName());
        assertLogged(emittedLog, Level.INFO, "Created the initial administrator");
    }

    @Test
    void multiTenancyCreatesTheAccountThatSpansTheDomains() {
        creationApplies();
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(true);

        account(environment()).provision();

        eu.domibus.api.user.User created = createdAccount();
        assertEquals("super", created.getUserName());
        assertEquals(List.of(AuthRole.ROLE_AP_ADMIN.name()), created.getAuthorities());
        assertEquals("default", created.getDomain());
        verify(userDao).findByRole(AuthRole.ROLE_AP_ADMIN);
    }

    @Test
    void singleTenancyCreatesTheAccountOfItsOwnRole() {
        creationApplies();
        singleTenancy();

        account(environment()).provision();

        eu.domibus.api.user.User created = createdAccount();
        assertEquals(List.of(AuthRole.ROLE_ADMIN.name()), created.getAuthorities());
        assertEquals(UserState.NEW.name(), created.getStatus());
        assertTrue(created.isActive());
        verify(userDao).findByRole(AuthRole.ROLE_ADMIN);
    }

    @Test
    void anExternalAuthenticationProviderOwnsItsOwnAccounts() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED)).thenReturn(true);
        writePreset(PRESET_PASSWORD);

        account(environment()).provision();

        verifyNoInteractions(userDao, userPersistenceService);
        assertFalse(Files.exists(presetFile()), "the answer is consumed by the start that finds it, used or not");
    }

    @Test
    void anInstallationThatDisabledTheCreationGetsNoAccount() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED)).thenReturn(false);
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE)).thenReturn(false);

        account(environment()).provision();

        verifyNoInteractions(userDao, userPersistenceService);
    }

    @Test
    void anUndeliverablePasswordCreatesNoAccount() {
        creationApplies();
        singleTenancy();
        Map<String, String> environment = environment();
        environment.put(HarmonyInitialAdminAccount.SECURITY_DIRECTORY_VARIABLE,
                writeFile(installation.resolve("occupied"), "not a directory").toString());

        assertThrows(UserManagementException.class, () -> account(environment).provision());

        verifyNoInteractions(userPersistenceService);
    }

    @Test
    void outsideAPlatformThePasswordIsGeneratedWithoutADeliveryTarget() {
        creationApplies();
        singleTenancy();
        Map<String, String> environment = environment();
        environment.remove(HarmonyInitialAdminAccount.SECURITY_DIRECTORY_VARIABLE);

        account(environment).provision();

        assertFalse(createdAccount().getPassword().isEmpty());
        assertLogged(emittedLog, Level.WARN, "no delivery target is configured");
    }

    @Test
    void aDeactivatedAdministratorIsRecoveredInPlace() {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environment()).provision();

        verify(userPersistenceService, never()).updateUsers(any());
        verify(userPersistenceService).reGenerateDefaultPassword(eq("admin"), anyString());
        assertEquals(RETIRED_ID, retired.getEntityId(), "the identity is recovered, never replaced");
    }

    @Test
    void aSoftDeletedAdministratorIsUndeletedBeforeTheNativeRoutesRun() {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);
        retired.setDeleted(true);

        account(environment()).provision();

        assertFalse(retired.isDeleted(), "the native routes load through the query that filters deleted rows out");
        InOrder recovery = inOrder(userDao, userPersistenceService);
        recovery.verify(userDao).update(retired, true);
        recovery.verify(userPersistenceService).reGenerateDefaultPassword(eq("admin"), anyString());
    }

    @Test
    void theLockingPolicyMeetsTheRetiredRowWithAnActiveView() {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environment()).provision();

        ArgumentCaptor<eu.domibus.api.user.User> view = ArgumentCaptor.captor();
        verify(securityPolicyManager).applyLockingPolicyOnUpdate(view.capture(), eq(retired));
        assertTrue(view.getValue().isActive(),
                "an inactive entity meeting an active view is what clears the suspension and the attempts");
        assertEquals(List.of(AuthRole.ROLE_ADMIN.name()), view.getValue().getAuthorities());
    }

    @Test
    void theLockingPolicyRunsBeforeTheRegenerationThatActivates() {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environment()).provision();

        InOrder recovery = inOrder(securityPolicyManager, userPersistenceService);
        recovery.verify(securityPolicyManager).applyLockingPolicyOnUpdate(any(), eq(retired));
        recovery.verify(userPersistenceService).reGenerateDefaultPassword(eq("admin"), anyString());
        assertFalse(retired.isActive(),
                "the recovery activates nothing of its own: the regeneration is the route that does");
    }

    @Test
    void theRecoveredCredentialIsReplacedThroughTheNativeRegeneration() throws IOException {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environment()).provision();

        ArgumentCaptor<String> password = ArgumentCaptor.captor();
        verify(userPersistenceService).reGenerateDefaultPassword(eq("admin"), password.capture());
        assertTrue(Files.readString(credentialsFile(), StandardCharsets.UTF_8)
                        .contains("Password: " + password.getValue()),
                "the operator reads the password the account is given");
        verify(userDao).update(retired);
        assertFalse(retired.hasDefaultPassword(), "both arms leave the account owning its password");
    }

    @Test
    void theRecoveryDeliversBeforeItTouchesTheDatabase() {
        creationApplies();
        singleTenancy();
        User retired = theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);
        doAnswer(invocation -> {
            assertTrue(Files.exists(credentialsFile()),
                    "a recovery whose password was never written anywhere locks the operator out");
            return null;
        }).when(securityPolicyManager).applyLockingPolicyOnUpdate(any(), any());

        account(environment()).provision();

        verify(securityPolicyManager).applyLockingPolicyOnUpdate(any(), eq(retired));
    }

    @Test
    void anOperatorSuppliedPasswordRecoversWithNoDelivery() {
        creationApplies();
        singleTenancy();
        theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE, OPERATOR_PASSWORD)).provision();

        verify(userPersistenceService).reGenerateDefaultPassword("admin", OPERATOR_PASSWORD);
        assertFalse(Files.exists(credentialsFile()), "the operator supplied the value, so there is nothing to deliver");
    }

    @Test
    void anOrdinaryIdentityHoldingTheNameIsRefusedAndLeftAlone() {
        creationApplies();
        singleTenancy();
        User ordinary = ordinaryIdentity("admin");
        theNameIsHeldBy(ordinary);

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService, securityPolicyManager);
        verify(userDao, never()).update(any(User.class));
        assertTrue(ordinary.isActive(), "an ordinary identity is never promoted, renamed or retired automatically");
        assertFalse(Files.exists(credentialsFile()), "a refusal never delivers credentials that open nothing");
        assertLogged(emittedLog, Level.ERROR, "is held by an identity this installation cannot use as its administrator");
    }

    @Test
    void multiTenancyRefusesADomainAdministratorHoldingTheName() {
        creationApplies();
        multiTenancy();
        theNameIsHeldBy(retiredAdministrator("super", AuthRole.ROLE_ADMIN));

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService, securityPolicyManager, userDomainService);
        assertLogged(emittedLog, Level.ERROR, "is held by an identity this installation cannot use as its administrator");
    }

    @Test
    void multiTenancyKeepsTheValidDomainTheAccountAlreadyPrefers() {
        creationApplies();
        multiTenancy();
        theNameIsHeldByTheRetiredAdministrator("super", AuthRole.ROLE_AP_ADMIN);
        when(userDomainService.getPreferredDomainForUser("super")).thenReturn("taxud");

        account(environment()).provision();

        verify(domainService).validateDomain("taxud");
        verify(userDomainService, never()).setPreferredDomainForUser(anyString(), anyString());
        verify(userPersistenceService).reGenerateDefaultPassword(eq("super"), anyString());
    }

    @Test
    void multiTenancyRefusesAnAccountWithNoPreferredDomain() {
        creationApplies();
        multiTenancy();
        theNameIsHeldBy(retiredAdministrator("super", AuthRole.ROLE_AP_ADMIN));
        when(userDomainService.getPreferredDomainForUser("super")).thenReturn(null);

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService, securityPolicyManager);
        assertFalse(Files.exists(credentialsFile()), "a refusal never delivers credentials that open nothing");
        assertLogged(emittedLog, Level.ERROR, "no preferred domain");
    }

    @Test
    void multiTenancyRefusesAnAccountWhosePreferredDomainIsUnknown() {
        creationApplies();
        multiTenancy();
        theNameIsHeldBy(retiredAdministrator("super", AuthRole.ROLE_AP_ADMIN));
        when(userDomainService.getPreferredDomainForUser("super")).thenReturn("retired-domain");
        doThrow(new DomibusDomainException("Domain [retired-domain] is not in the list of valid domains."))
                .when(domainService).validateDomain("retired-domain");

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService, securityPolicyManager);
        assertLogged(emittedLog, Level.ERROR, "is not a valid domain");
    }

    @Test
    void aRefusedRecoveryStillConsumesThePreset() {
        creationApplies();
        singleTenancy();
        theNameIsHeldBy(ordinaryIdentity("admin"));
        writePreset(PRESET_PASSWORD);

        account(environment()).provision();

        assertFalse(Files.exists(presetFile()), "the answer is consumed by the start that finds it, used or not");
        verifyNoInteractions(userPersistenceService);
    }

    @Test
    void theRecoveryAnnouncesARecoveryAndNeverACreation() {
        creationApplies();
        singleTenancy();
        theNameIsHeldByTheRetiredAdministrator("admin", AuthRole.ROLE_ADMIN);

        account(environment()).provision();

        assertLogged(emittedLog, Level.INFO, "Recovered the existing administrator [admin]");
        boolean announcedACreation = emittedLog.list.stream()
                .anyMatch(event -> event.getFormattedMessage().contains("Created the initial administrator"));
        assertFalse(announcedACreation, "nothing was created, so nothing announces a creation");
    }

    @Test
    void moreThanOneRowCarryingTheNameIsRefusedBeforeAnyDelivery() {
        creationApplies();
        singleTenancy();
        theNameIsHeldBy(retiredAdministrator("admin", AuthRole.ROLE_ADMIN),
                retiredAdministrator("admin", AuthRole.ROLE_ADMIN));

        account(environment()).provision();

        verifyNoInteractions(userPersistenceService, securityPolicyManager);
        assertFalse(Files.exists(credentialsFile()), "a refusal never delivers credentials that open nothing");
        assertLogged(emittedLog, Level.ERROR, "resolves to an incoherent state [2 identities carry it]");
    }

    private void creationApplies() {
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED)).thenReturn(false);
        when(domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE)).thenReturn(true);
    }

    @Test
    void aSuppliedShortPasswordRefusesBeforeAnyAccountWrite() {
        creationApplies();
        singleTenancy();
        var rejection = new DomibusCoreException("policy refusal");
        doThrow(rejection).when(securityPolicyManager).validateComplexity("admin", "short");
        assertThrows(DomibusCoreException.class,
                () -> account(environmentWith(HarmonyInitialAdminAccount.PASSWORD_VARIABLE, "short")).provision());
        verifyNoInteractions(userPersistenceService);
        verify(userDao, never()).update(any(User.class));
        assertFalse(Files.exists(credentialsFile()));
    }

    @Test
    void aGeneratedPasswordRejectedByACustomPatternRefusesBeforeDeliveryOrWrite() {
        creationApplies();
        singleTenancy();
        // A custom policy demanding 40 characters cannot accept the generator's 24.
        doAnswer(invocation -> {
            String password = invocation.getArgument(1);
            assertEquals(24, password.length());
            if (!password.matches("^.{40}$")) {
                throw new DomibusCoreException("policy refusal");
            }
            return null;
        }).when(securityPolicyManager).validateComplexity(eq("admin"), anyString());
        var refusal = assertThrows(DomibusCoreException.class,
                () -> account(environment()).provision());
        assertTrue(refusal.getMessage().contains("domibus.passwordPolicy.pattern"));
        assertTrue(refusal.getMessage().contains("24 characters"));
        verifyNoInteractions(userPersistenceService);
        assertFalse(Files.exists(credentialsFile()));
    }

    private void singleTenancy() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(false);
    }

    private void multiTenancy() {
        when(domibusConfigurationService.isMultiTenantAware()).thenReturn(true);
    }

    /** The account a supplied password creates, as the step reads it back to accept the password. */
    private User theCreatedAccountIsLoadedBack() {
        User stored = activeAdministrator();
        theAccountIsLoadedBack(stored);
        return stored;
    }

    private void theAccountIsLoadedBack(User account) {
        when(userDao.loadUserByUsername(anyString())).thenReturn(account);
    }

    /** Every row the selected name resolves to, whatever state it is in. */
    private void theNameIsHeldBy(User... rows) {
        when(userDao.findByUserNameIncludingDeleted(anyString())).thenReturn(List.of(rows));
    }

    /** The retired row of a recovery, seen by the state-blind lookup and by the native routes alike. */
    private User theNameIsHeldByTheRetiredAdministrator(String name, AuthRole role) {
        User retired = retiredAdministrator(name, role);
        theNameIsHeldBy(retired);
        theAccountIsLoadedBack(retired);
        return retired;
    }

    private void administratorsWithRole(AuthRole role, User... administrators) {
        when(userDao.findByRole(role)).thenReturn(List.of(administrators));
    }

    private static User activeAdministrator() {
        User administrator = new User();
        administrator.setUserName("in-place");
        administrator.setActive(true);
        administrator.setDeleted(false);
        administrator.setDefaultPassword(true);
        return administrator;
    }

    private static User deletedAdministrator() {
        User administrator = activeAdministrator();
        administrator.setDeleted(true);
        return administrator;
    }

    private static User deactivatedAdministrator() {
        User administrator = activeAdministrator();
        administrator.setActive(false);
        return administrator;
    }

    /** The row an operator reset leaves behind: it still holds the name and can no longer log in. */
    private static User retiredAdministrator(String name, AuthRole role) {
        User administrator = identity(name, role);
        administrator.setEntityId(RETIRED_ID);
        administrator.setActive(false);
        administrator.setDefaultPassword(true);
        return administrator;
    }

    /** An account of the installation that happens to hold the name reserved for the administrator. */
    private static User ordinaryIdentity(String name) {
        return identity(name, AuthRole.ROLE_USER);
    }

    private static User identity(String name, AuthRole role) {
        User identity = new User();
        identity.setUserName(name);
        identity.setActive(true);
        identity.setDeleted(false);
        identity.setDefaultPassword(false);
        identity.addRole(new UserRole(role.name()));
        return identity;
    }

    /** The account handed to the persistence service, which is the only creation route. */
    private eu.domibus.api.user.User createdAccount() {
        ArgumentCaptor<List<eu.domibus.api.user.User>> accounts = ArgumentCaptor.captor();
        verify(userPersistenceService).updateUsers(accounts.capture());
        assertEquals(1, accounts.getValue().size(), "one start creates one account");
        return accounts.getValue().get(0);
    }

    private HarmonyInitialAdminAccount account(Map<String, String> environment) {
        return new HarmonyInitialAdminAccount(userDao, userPersistenceService, domibusPropertyProvider,
                domibusConfigurationService, securityPolicyManager, userDomainService, domainService,
                environment);
    }

    /** The variables a Harmony platform always resolves, without an operator answer in them. */
    private Map<String, String> environment() {
        Map<String, String> environment = new HashMap<>();
        environment.put(HarmonyInitialAdminAccount.SECURITY_DIRECTORY_VARIABLE, securityDirectory().toString());
        return environment;
    }

    private Map<String, String> environmentWith(String variable, String value) {
        Map<String, String> environment = environment();
        environment.put(variable, value);
        return environment;
    }

    private Path securityDirectory() {
        return installation.resolve("data").resolve("security");
    }

    private Path presetFile() {
        return securityDirectory()
                .resolve(HarmonyInitialAdminAccount.CREDENTIALS_DIRECTORY_NAME)
                .resolve(HarmonyInitialAdminAccount.PRESET_FILE_NAME);
    }

    private Path credentialsFile() {
        return securityDirectory().resolve(HarmonyInitialAdminAccount.CREDENTIALS_DIRECTORY_NAME).resolve(HarmonyInitialAdminAccount.CREDENTIALS_FILE_NAME);
    }

    private void writePreset(String password) {
        writeFile(presetFile(), password);
    }

    private static Path writeFile(Path file, String content) {
        try {
            Files.createDirectories(file.getParent());
            return Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException writeFailure) {
            throw new UncheckedIOException(writeFailure);
        }
    }

    private static Logger componentLogger() {
        return (Logger) LoggerFactory.getLogger(HarmonyInitialAdminAccount.class);
    }
}
