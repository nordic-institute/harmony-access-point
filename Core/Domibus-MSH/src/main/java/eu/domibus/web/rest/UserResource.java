package eu.domibus.web.rest;

import com.google.common.base.Strings;
import com.google.common.collect.ImmutableMap;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainTaskException;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.AuthUtils;
import eu.domibus.api.user.User;
import eu.domibus.api.user.UserManagementException;
import eu.domibus.api.user.UserRole;
import eu.domibus.api.user.UserState;
import eu.domibus.core.converter.AuthCoreMapper;
import eu.domibus.core.user.UserService;
import eu.domibus.core.user.multitenancy.AllUsersManagementServiceImpl;
import eu.domibus.core.user.ui.UserManagementServiceImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.error.ErrorHandlerService;
import eu.domibus.web.rest.ro.ErrorRO;
import eu.domibus.web.rest.ro.UserFilterRequestRO;
import eu.domibus.web.rest.ro.UserResponseRO;
import eu.domibus.web.rest.ro.UserResultRO;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * @author Thomas Dussart
 * @since 3.3
 */
@RestController
@RequestMapping(value = "/rest/internal/admin/user")
@Validated
public class UserResource extends BaseResource {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserResource.class);

    private final UserService allUserManagementService;

    private final UserService userManagementService;

    private final AuthCoreMapper authCoreMapper;

    private final AuthUtils authUtils;

    private final ErrorHandlerService errorHandlerService;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomainService domainService;

    private final DomainContextProvider domainContextProvider;

    public UserResource(@Lazy @Qualifier(AllUsersManagementServiceImpl.BEAN_NAME) UserService allUserManagementService,
                        @Lazy @Qualifier(UserManagementServiceImpl.BEAN_NAME) UserService userManagementService,
                        AuthCoreMapper authCoreMapper,
                        AuthUtils authUtils,
                        ErrorHandlerService errorHandlerService,
                        DomibusPropertyProvider domibusPropertyProvider,
                        DomainService domainService,
                        DomainContextProvider domainContextProvider) {
        this.allUserManagementService = allUserManagementService;
        this.userManagementService = userManagementService;
        this.authCoreMapper = authCoreMapper;
        this.authUtils = authUtils;
        this.errorHandlerService = errorHandlerService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainService = domainService;
        this.domainContextProvider = domainContextProvider;
    }

    @ExceptionHandler({UserManagementException.class})
    public ResponseEntity<ErrorRO> handleUserManagementException(UserManagementException ex) {
        return errorHandlerService.createResponse(ex, HttpStatus.CONFLICT);
    }

    @ExceptionHandler({DomainTaskException.class})
    public ResponseEntity<ErrorRO> handleDomainException(DomainTaskException ex) {
        //We caught it here just to check for UserManagementException and put HttpStatus.CONFLICT;  otherwise we would have delegated to general error handler
        Throwable rootException = ExceptionUtils.getRootCause(ex);
        if (rootException instanceof UserManagementException) {
            return handleUserManagementException((UserManagementException) rootException);
        }
        return errorHandlerService.createResponse(ex);
    }

    /**
     * {@inheritDoc}
     */
    @GetMapping(value = {"/users"})
    public List<UserResponseRO> getUsers(UserFilterRequestRO request) {
        LOG.debug("Retrieving users");

        if (request.getPageStart() < 0) {
            request.setPageStart(0);
        }

        if (request.getPageSize() <= 0) {
            request.setPageSize(Integer.MAX_VALUE);
        }

        List<User> users = getUserService().findUsersWithFilters(
                request.getAuthRole(),
                request.getUserName(),
                request.getDeleted(),
                request.getPageStart(),
                request.getPageSize());

        return prepareResponse(users);
    }

    @PutMapping(value = {"/users"})
    public void updateUsers(@RequestBody @Valid List<UserResponseRO> userROS) {
        LOG.debug("Update Users was called: {}", userROS);
        validateUsers(userROS);
        updateUserRoles(userROS);
        List<User> users = authCoreMapper.userResponseROListToUserList(userROS);
        getUserService().updateUsers(users);
    }

    @GetMapping(value = {"/roles"})
    public List<String> userRoles() {
        List<String> result = new ArrayList<>();
        List<UserRole> userRoles = getUserService().findUserRoles();
        for (UserRole userRole : userRoles) {
            result.add(userRole.getRole());
        }

        // ROLE_AP_ADMIN role is available only to superusers
        if (authUtils.isSuperAdmin()) {
            result.add(AuthRole.ROLE_AP_ADMIN.name());
        }

        return result;
    }

    /**
     * This method returns a CSV file with the contents of User table
     *
     * @return CSV file with the contents of User table
     */
    @GetMapping(path = "/csv")
    public ResponseEntity<String> getCsv(UserFilterRequestRO request) {
        request.setPageStart(0);
        request.setPageSize(getCsvService().getPageSizeForExport());
        final UserResultRO result = retrieveAndPackageUsers(request);

        getCsvService().validateMaxRows(result.getEntries().size(),
                () -> getUserService().countUsers(request.getAuthRole(), request.getUserName(), request.getDeleted()));


        return exportToCSV(result.getEntries(),
                UserResponseRO.class,
                ImmutableMap.of(
                        "UserName" .toUpperCase(), "User Name",
                        "Roles" .toUpperCase(), "Role",
                        "DomainName" .toUpperCase(), "Domain"
                ),
                domibusPropertyProvider.isMultiTenantAware() ?
                        Arrays.asList("authorities", "status", "password", "suspended", "domain") :
                        Arrays.asList("authorities", "status", "password", "suspended", "domain", "domainName"),
                "users");
    }

    private UserService getUserService() {
        if (authUtils.isSuperAdmin()) {
            return allUserManagementService;
        } else {
            return userManagementService;
        }
    }

    protected UserResultRO retrieveAndPackageUsers(UserFilterRequestRO request) {
        LOG.debug("Retrieving users.");
        List<User> users = getUserService().findUsersWithFilters(request.getAuthRole(), request.getUserName(), request.getDeleted(),
                request.getPageStart(), request.getPageSize());
        List<UserResponseRO> userResponseROS = prepareResponse(users);
        UserResultRO result = new UserResultRO();
        result.setEntries(userResponseROS);
        result.setPage(request.getPageStart());
        result.setPageSize(request.getPageSize());

        return result;
    }


    private void validateUsers(List<UserResponseRO> users) {
        users.forEach(user -> {
            if (user.isDeleted()) {
                return;
            }

            if (Strings.isNullOrEmpty(user.getUserName())) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "User name cannot be null.");
            }

            if (Strings.isNullOrEmpty(user.getRoles())) {
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_001, "User role cannot be null.");
            }

            if (StringUtils.isEmpty(user.getDomain())) {
                throw new DomainTaskException("User domain cannot be null.");
            }

            if (!domainService.getDomains().stream().anyMatch(d -> user.getDomain().equalsIgnoreCase(d.getCode()))) {
                throw new DomainTaskException("Unknown domain (" + user.getDomain() + ")");
            }

            // In multi-tenant mode, a domain admin must not create/update users in a different domain
            if (!authUtils.isSuperAdmin()) {
                final Domain currentDomain = domainContextProvider.getCurrentDomainSafely();
                final String currentDomainCode = currentDomain != null ? currentDomain.getCode() : null;
                if (currentDomainCode != null && !currentDomainCode.equalsIgnoreCase(user.getDomain())) {
                    throw new eu.domibus.api.exceptions.RequestValidationException(
                            "Users can only be managed in the current domain. Current domain: '" + currentDomainCode + "', requested user domain: '" + user.getDomain() + "'.");
                }
            }
        });
    }

    private void updateUserRoles(List<UserResponseRO> userROS) {
        for (UserResponseRO userRo : userROS) {
            if (Objects.equals(userRo.getStatus(), UserState.NEW.name()) || Objects.equals(userRo.getStatus(), UserState.UPDATED.name())) {
                List<String> auths = Arrays.asList(userRo.getRoles().split(","));
                userRo.setAuthorities(auths);
            }
        }
    }

    /**
     * convert User to UserResponseRO.
     *
     * @param users
     * @return a list of
     */
    protected List<UserResponseRO> prepareResponse(List<User> users) {
        List<UserResponseRO> userResponseROS = authCoreMapper.userListToUserResponseROList(users);
        for (UserResponseRO userResponseRO : userResponseROS) {
            Domain domain = domainService.getDomain(userResponseRO.getDomain());
            userResponseRO.setDomainName(domain == null ? null : domain.getName());
            userResponseRO.setStatus("PERSISTED");
            userResponseRO.updateRolesField();
        }
        return userResponseROS;

    }

}
