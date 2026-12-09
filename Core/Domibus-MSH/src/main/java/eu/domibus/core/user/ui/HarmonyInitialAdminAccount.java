package eu.domibus.core.user.ui;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.UserDomainService;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.api.user.UserState;
import eu.domibus.core.util.HarmonyPasswordGenerator;
import eu.domibus.core.multitenancy.DomibusDomainException;
import eu.domibus.core.property.env.HarmonyEnvironmentSecret;
import eu.domibus.core.user.UserPersistenceService;
import eu.domibus.core.user.ui.security.ConsoleUserSecurityPolicyManager;
import eu.domibus.core.util.HarmonyFileWriter;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;

/**
 * The administrator account an installation needs to be able to log in for the first time, created
 * at the first start that finds none.
 *
 * <p>Creating it belongs here, in the application that owns accounts, credential policy and the
 * audit trail, rather than in whatever installed the application. The installer only collects the
 * operator's answer and transports it: an environment variable where the platform has one, a
 * one-shot file where it does not.
 *
 * <p>The password comes from the first channel that carries one: the operator's own variable, then
 * the file an installer left for this start, then a generated password. A generated password is
 * delivered to a file only its owner can read, before the account exists, and never reaches a log
 * line. Only its path does.
 *
 * <p>A supplied password must satisfy the installation's effective password policy before an
 * account is created or recovered. An accepted value is used exactly as supplied. Generated
 * passwords are validated before delivery as well. Neither account is asked to change its
 * password at the first login, so the credential an operator receives is the credential that works.
 *
 * <p>The account is settled only when no active administrator exists, and what happens then depends
 * on the name this installation gives its first administrator:
 *
 * <ul>
 * <li>a row is created only when that name is free,</li>
 * <li>a row that already carries it and is this installation's own administrative identity is
 * recovered in place, keeping its primary key, its roles and its password history,</li>
 * <li>with no password supplied, a new one is generated and delivered to the credentials file,</li>
 * <li>with a password supplied through the environment variable, its {@code _FILE} companion or the
 * installer preset, that exact value is used and no delivery file is written,</li>
 * <li>a name held by an identity this installation cannot use as its administrator, or a name that
 * resolves to an incoherent state, is logged and changes nothing.</li>
 * </ul>
 *
 * <p>A failure here is logged by the start that called it and stops nothing: the same evaluation
 * runs at every start, so a transient fault heals itself and a persistent one is visible at each
 * boot.
 */
@Service
public class HarmonyInitialAdminAccount {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyInitialAdminAccount.class);

    static final String USERNAME_VARIABLE = "HARMONY_AUTH_CONSOLE_ADMIN_USERNAME";

    static final String PASSWORD_VARIABLE = "HARMONY_AUTH_CONSOLE_ADMIN_PASSWORD";

    /**
     * Holds the preset an installer collected and the delivery the operator reads, on the storage
     * a cluster shares.
     */
    static final String SECURITY_DIRECTORY_VARIABLE = "HARMONY_SECURITY_DIR";

    /** The credential class of the security directory, where the preset and the delivery both live. */
    static final String CREDENTIALS_DIRECTORY_NAME = "credentials";

    static final String PRESET_FILE_NAME = "admin-password.preset";

    static final String CREDENTIALS_FILE_NAME = "initial-admin-credentials";

    static final String CREDENTIALS_TITLE = "Harmony AP initial admin credentials";

    private final UserDao userDao;

    private final UserPersistenceService userPersistenceService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomibusConfigurationService domibusConfigurationService;

    private final ConsoleUserSecurityPolicyManager securityPolicyManager;

    private final UserDomainService userDomainService;

    private final DomainService domainService;

    private final Map<String, String> environment;

    private final HarmonyEnvironmentSecret secrets;

    @Autowired
    public HarmonyInitialAdminAccount(UserDao userDao,
                                      UserPersistenceService userPersistenceService,
                                      DomibusPropertyProvider domibusPropertyProvider,
                                      DomibusConfigurationService domibusConfigurationService,
                                      ConsoleUserSecurityPolicyManager securityPolicyManager,
                                      UserDomainService userDomainService,
                                      DomainService domainService) {
        this(userDao, userPersistenceService, domibusPropertyProvider, domibusConfigurationService,
                securityPolicyManager, userDomainService, domainService, System.getenv());
    }

    /** The environment arrives as a map so a test drives the same code the start runs. */
    HarmonyInitialAdminAccount(UserDao userDao,
                               UserPersistenceService userPersistenceService,
                               DomibusPropertyProvider domibusPropertyProvider,
                               DomibusConfigurationService domibusConfigurationService,
                               ConsoleUserSecurityPolicyManager securityPolicyManager,
                               UserDomainService userDomainService,
                               DomainService domainService,
                               Map<String, String> environment) {
        this.userDao = userDao;
        this.userPersistenceService = userPersistenceService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domibusConfigurationService = domibusConfigurationService;
        this.securityPolicyManager = securityPolicyManager;
        this.userDomainService = userDomainService;
        this.domainService = domainService;
        this.environment = environment;
        this.secrets = new HarmonyEnvironmentSecret(environment::get);
    }

    @Transactional
    public void provision() {
        String presetPassword = takePresetPassword();

        if (domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED)) {
            LOG.debug("Accounts come from the external authentication provider, so no administrator is created here");
            return;
        }
        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE)) {
            LOG.debug("Creating the initial administrator is disabled by [{}]", DOMIBUS_PASSWORD_POLICY_DEFAULT_USER_CREATE);
            return;
        }
        if (hasAdministratorThatCanLogIn()) {
            LOG.debug("An administrator with role [{}] can log in, so no initial account is created", adminRole());
            return;
        }

        String userName = userName();
        List<User> usersWithName = userDao.findByUserNameIncludingDeleted(userName);
        if (usersWithName.size() > 1) {
            refuseIncoherentState(userName, usersWithName.size() + " identities carry it");
            return;
        }
        if (usersWithName.isEmpty()) {
            create(userName, presetPassword);
            return;
        }
        recover(usersWithName.get(0), userName, presetPassword);
    }

    private void create(String userName, String presetPassword) {
        String suppliedPassword = suppliedPassword(presetPassword);
        String password = passwordToUse(userName, suppliedPassword);
        if (StringUtils.isEmpty(suppliedPassword)) {
            createWithGeneratedPassword(userName, password);
        } else {
            createWithSuppliedPassword(userName, password);
        }
        LOG.info("Created the initial administrator [{}]", userName);
    }

    /**
     * Brings the identity that already holds the name back instead of inserting an account beside
     * it, which the name's own uniqueness would refuse anyway. Whether that identity is this
     * installation's administrator is decided before a password is generated, so a refusal never
     * overwrites the delivery an operator may still be using.
     */
    private void recover(User administrator, String userName, String presetPassword) {
        if (!administrator.hasRole(adminRole())) {
            refuseIneligibleIdentity(userName);
            return;
        }
        String incoherentState = incoherentState(administrator);
        if (incoherentState != null) {
            refuseIncoherentState(userName, incoherentState);
            return;
        }

        String password = passwordToUse(userName, suppliedPassword(presetPassword));

        undoSoftDelete(administrator);
        // Clears the suspension and the failed attempts the retired row carries, and raises the
        // console's enabled alert. The activation itself arrives with the credential below.
        securityPolicyManager.applyLockingPolicyOnUpdate(newAdministrator(userName, password), administrator);
        // The one native route that takes a password exactly as given: it saves the old one to
        // history, encodes the new one, stamps the change date and activates the row. The
        // insert-time exemption it sets is turned off right afterwards, as at creation.
        userPersistenceService.reGenerateDefaultPassword(userName, password);
        clearPasswordChangeRequired(userName);
        LOG.info("Recovered the existing administrator [{}]", userName);
    }

    /**
     * The native routes load the account through the query that filters deleted rows out, so a soft
     * delete is undone and flushed before any of them runs.
     */
    private void undoSoftDelete(User administrator) {
        if (!administrator.isDeleted()) {
            return;
        }
        administrator.setDeleted(false);
        userDao.update(administrator, true);
    }

    /**
     * What makes an identity holding the name unusable as this installation's administrator even
     * though it carries the role, or null when nothing does. Multitenancy authenticates the account
     * that spans the domains through its preferred domain, so an absent or unknown one is a state to
     * report and never a value to overwrite: any valid domain is the operator's own choice.
     */
    private String incoherentState(User administrator) {
        if (!domibusConfigurationService.isMultiTenantAware()) {
            return null;
        }
        String preferredDomain = userDomainService.getPreferredDomainForUser(administrator.getUserName());
        if (StringUtils.isBlank(preferredDomain)) {
            return "it carries the administrator role with no preferred domain";
        }
        try {
            domainService.validateDomain(preferredDomain);
        } catch (DomibusDomainException unknownDomain) {
            LOG.debug("The preferred domain of [{}] did not validate", administrator.getUserName(), unknownDomain);
            return "its preferred domain [" + preferredDomain + "] is not a valid domain";
        }
        return null;
    }

    private void refuseIneligibleIdentity(String userName) {
        LOG.error("Cannot settle the initial administrator: the name [{}] is held by an identity this"
                + " installation cannot use as its administrator. Nothing was changed and no credentials"
                + " were delivered. Set " + USERNAME_VARIABLE + " to a free name, or correct the"
                + " role and scope of that identity deliberately, and restart.", userName);
    }

    private void refuseIncoherentState(String userName, String state) {
        LOG.error("Cannot settle the initial administrator: the name [{}] resolves to an incoherent state"
                + " [{}]. Nothing was changed and no credentials were delivered. Resolve that state and"
                + " restart.", userName, state);
    }

    /** The operator's own value, from the variable this start reads or the preset it consumed. */
    private String suppliedPassword(String presetPassword) {
        return StringUtils.defaultIfEmpty(secrets.read(PASSWORD_VARIABLE), presetPassword);
    }

    private String passwordToUse(String userName, String suppliedPassword) {
        if (StringUtils.isEmpty(suppliedPassword)) {
            return generatedAndDeliveredPassword(userName);
        }
        securityPolicyManager.validateComplexity(userName, suppliedPassword);
        return suppliedPassword;
    }

    private String generatedAndDeliveredPassword(String userName) {
        String password = HarmonyPasswordGenerator.generate();
        try {
            securityPolicyManager.validateComplexity(userName, password);
        } catch (DomibusCoreException rejected) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001,
                    "The generated administrator password does not satisfy domibus.passwordPolicy.pattern."
                            + " The generator produces 24 characters from printable ASCII.");
        }
        deliverCredentials(userName, password);
        return password;
    }

    private void createWithGeneratedPassword(String userName, String password) {
        eu.domibus.api.user.User account = newAdministrator(userName, password);
        // The generated password was validated against the effective policy before delivery.
        account.setDefaultPassword(false);
        userPersistenceService.updateUsers(List.of(account));
    }

    private void createWithSuppliedPassword(String userName, String password) {
        eu.domibus.api.user.User account = newAdministrator(userName, password);
        // The supplied password was validated before this call. Clear the insert-time exemption afterwards
        // because the account is the operator's choice from the start.
        account.setDefaultPassword(true);
        userPersistenceService.updateUsers(List.of(account));
        clearPasswordChangeRequired(userName);
    }

    private eu.domibus.api.user.User newAdministrator(String userName, String password) {
        eu.domibus.api.user.User account = new eu.domibus.api.user.User();
        account.setUserName(userName);
        account.setStatus(UserState.NEW.name());
        account.setAuthorities(List.of(adminRole().name()));
        account.setActive(true);
        account.setPassword(password);
        if (domibusConfigurationService.isMultiTenantAware()) {
            account.setDomain(DomainService.DEFAULT_DOMAIN.getCode());
        }
        return account;
    }

    /**
     * Turns off the insert-time exemption on the stored account. It travels as a load, a change and
     * an update of the entity, which is audited like every other change to an account and leaves the
     * password untouched after the bootstrap has validated its complexity.
     */
    private void clearPasswordChangeRequired(String userName) {
        User account = userDao.loadUserByUsername(userName);
        account.setDefaultPassword(false);
        userDao.update(account);
    }

    /**
     * Whether an administrator that can actually log in exists: the predicate the console applies
     * when it refuses to remove the last one. A deleted or deactivated one does not count.
     */
    private boolean hasAdministratorThatCanLogIn() {
        return userDao.findByRole(adminRole()).stream()
                .anyMatch(user -> !user.isDeleted() && user.isActive());
    }

    /** Single tenancy administers with one role, multitenancy with the role that spans the domains. */
    private AuthRole adminRole() {
        return domibusConfigurationService.isMultiTenantAware() ? AuthRole.ROLE_AP_ADMIN : AuthRole.ROLE_ADMIN;
    }

    /** The name the operator chose, or the name each tenancy shape gives its first account. */
    private String userName() {
        String chosen = environment.get(USERNAME_VARIABLE);
        if (StringUtils.isNotBlank(chosen)) {
            return chosen;
        }
        return domibusConfigurationService.isMultiTenantAware() ? "super" : "admin";
    }

    /**
     * The password an installer collected for this installation, if it left one. It is read and
     * removed on the same start whether or not this start uses it: it answers one installation and
     * must never become a standing channel that outlives the answer.
     */
    private String takePresetPassword() {
        Path preset = presetFile();
        if (preset == null || !Files.isRegularFile(preset)) {
            return null;
        }
        String password;
        try {
            // Shell writers terminate their lines, so the medium adds what the password does not
            // own. Everything else survives byte for byte, trailing spaces included.
            password = HarmonyEnvironmentSecret.stripTrailingLineTerminators(Files.readString(preset, StandardCharsets.UTF_8));
            Files.delete(preset);
        } catch (IOException presetFailure) {
            throw new UserManagementException("Could not consume the administrator password left at ["
                    + preset + "]: " + presetFailure.getMessage());
        }
        return StringUtils.isEmpty(password) ? null : password;
    }

    /**
     * Writes the generated credentials where the operator retrieves them once, before the account is
     * created or changed. A start that dies in between leaves a file no account matches, and the
     * next start regenerates and overwrites it. The opposite order can leave an account whose
     * password was never written anywhere.
     */
    private void deliverCredentials(String userName, String password) {
        Path credentialsFile = credentialsFile();
        if (credentialsFile == null) {
            LOG.warn("An administrator password was generated but no delivery target is configured "
                    + "([{}] is not set), so it cannot be retrieved", SECURITY_DIRECTORY_VARIABLE);
            return;
        }
        writeOwnerOnly(credentialsFile, CREDENTIALS_TITLE + System.lineSeparator()
                + System.lineSeparator()
                + "Username: " + userName + System.lineSeparator()
                + "Password: " + password + System.lineSeparator());
        // The sentence the operator guides and the platform tests read. It carries the path alone.
        LOG.info("Credentials saved to {}", credentialsFile);
    }

    /** The credential class of the security directory, or null outside a Harmony platform. */
    private Path credentialsDirectory() {
        String securityDirectory = environment.get(SECURITY_DIRECTORY_VARIABLE);
        return StringUtils.isBlank(securityDirectory)
                ? null
                : Paths.get(securityDirectory, CREDENTIALS_DIRECTORY_NAME);
    }

    /** Where an installer leaves the password it collected, on platforms that use a file for it. */
    private Path presetFile() {
        Path credentialsDirectory = credentialsDirectory();
        return credentialsDirectory == null ? null : credentialsDirectory.resolve(PRESET_FILE_NAME);
    }

    /**
     * The delivery target, beside the preset it answers. On a cluster the security directory is
     * shared, so the file is readable from every node instead of only from the one that generated
     * it. Null outside a Harmony platform, where no operator expects a file.
     */
    private Path credentialsFile() {
        Path credentialsDirectory = credentialsDirectory();
        return credentialsDirectory == null ? null : credentialsDirectory.resolve(CREDENTIALS_FILE_NAME);
    }

    private void writeOwnerOnly(Path destination, String content) {
        try {
            HarmonyFileWriter.writeAtomically(destination, content.getBytes(StandardCharsets.UTF_8), HarmonyFileWriter.OWNER_ONLY);
        } catch (IOException writeFailure) {
            throw new UserManagementException(
                    "Could not write the credentials file [" + destination + "]", writeFailure);
        }
    }

}
