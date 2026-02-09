package eu.domibus.tomcat.security;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.AuthRole;
import eu.domibus.api.security.DomibusUserDetails;
import eu.domibus.api.user.AtLeastOneDomainException;
import eu.domibus.web.security.DomibusUserDetailsImpl;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.cas.authentication.CasAssertionAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.AuthenticationUserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * The purpose of the class is to retrieve Spring Security UserDetails object for the CAS ticket validation request (CasAssertionAuthenticationToken).
 * The User object is mapped to local authorization object via AttributePrincipal name value.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
@Service
public class DomibusCasUserService implements AuthenticationUserDetailsService<CasAssertionAuthenticationToken> {

    private static final Logger LOG = LoggerFactory.getLogger(DomibusCasUserService.class);

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final DomainContextProvider domainContextProvider;

    private final DomainService domainService;

    public DomibusCasUserService(DomibusPropertyProvider domibusPropertyProvider,
                                 DomainContextProvider domainContextProvider,
                                 DomainService domainService) {
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainContextProvider = domainContextProvider;
        this.domainService = domainService;
    }

    @Override
    public DomibusUserDetails loadUserDetails(CasAssertionAuthenticationToken token) throws UsernameNotFoundException {
        DomibusUserDetails userDetails;

        try {
            String name = (String) token.getPrincipal();
            List<String> groups = parseGroupAttribute(token);
            userDetails = createUserDetails(name, groups);
        } catch (Exception ex) {
            LOG.error("Error when loading user details", ex);
            throw new UsernameNotFoundException("Cannot retrieve the user's details", ex);
        }
        validateDomains(userDetails);
        return userDetails;
    }

    private List<String> parseGroupAttribute(CasAssertionAuthenticationToken token) {
        List<String> groups = List.of();

        Object groupAttributeValue = token.getAssertion().getPrincipal().getAttributes().get("group");
        LOG.info("Parsing the group attribute value [{}]", groupAttributeValue);

        if (groupAttributeValue instanceof String) {
            groups = List.of((String) groupAttributeValue);
        }else if (groupAttributeValue instanceof LinkedList) {
            groups = (LinkedList<String>) groupAttributeValue;
        }else {
            LOG.error("The group attribute value not of required String or LinkedList type [{}]",
                    Optional.ofNullable(groupAttributeValue).map(Object::getClass).map(Class::getName).orElse("null"));
        }

        LOG.debug("Parsed the group attribute into the following list [{}]", groups);
        return groups;
    }

    /**
     * It reads the principals (LDAP groups) returned by ECAS and create UserDetails
     *
     * @param username
     * @param groups
     * @throws InvocationTargetException
     * @throws NoSuchMethodException
     * @throws ClassNotFoundException
     * @throws IllegalAccessException
     * @return DomibusUserDetails object
     */
    protected DomibusUserDetails createUserDetails(final String username, List<String> groups) {
        LOG.debug("createUserDetails for username: {} - start", username);
        List<AuthRole> authRoles = new LinkedList<>();
        Set<String> domainCodesFromLDAP = new HashSet<>();

        final String prefix = domibusPropertyProvider.getProperty(DOMIBUS_SSO_CAS_MAPPINGS_PREFIX);
        LOG.debug("createUserDetails - group prefix is: {}", prefix);

        final Map<String, AuthRole> userRoleMappings = retrieveUserRoleMappings();
        final Map<String, String> domainMappings = retrieveDomainMappings();

        groups.stream()
                .filter(group -> Strings.CS.startsWith(group, prefix))
                .forEach(group -> {
                    if (userRoleMappings.get(group) != null) {
                        authRoles.add(userRoleMappings.get(group));
                        LOG.debug("createUserDetails - authority added: {}", userRoleMappings.get(group));
                    } else if (domainMappings.get(group) != null) {
                        domainCodesFromLDAP.add(domainMappings.get(group));
                        LOG.debug("createUserDetails - domain added: {}", domainMappings.get(group));
                    } else {
                        LOG.debug("createUserDetails - group ignored: {}", group);
                    }
                });

        final GrantedAuthority highestAuthority = chooseHighestUserGroup(authRoles);
        final Domain domain = getFirstDomain(domainCodesFromLDAP);
        final Set<String> availableDomainCodes = getAvailableDomainCodes(domainCodesFromLDAP, highestAuthority);
        final List<GrantedAuthority> authorities = validateHighestAuthority(highestAuthority, domain);
        final String domainCode = getDomainCode(domain);

        DomibusUserDetails domibusUserDetails = new DomibusUserDetailsImpl(username, StringUtils.EMPTY, authorities);
        domibusUserDetails.setAvailableDomainCodes(availableDomainCodes);
        domibusUserDetails.setDefaultPasswordUsed(false);
        domibusUserDetails.setExternalAuthProvider(true);
        domibusUserDetails.setDaysTillExpiration(Integer.MAX_VALUE);
        domibusUserDetails.setDomain(domainCode);

        domainContextProvider.clearCurrentDomain();
        domainContextProvider.setCurrentDomainWithValidation(domainCode);

        LOG.debug("createUserDetails for username: {} - end", username);
        return domibusUserDetails;
    }

    protected GrantedAuthority chooseHighestUserGroup(final List<AuthRole> userGroups) {
        SimpleGrantedAuthority simpleGrantedAuthority = null;
        if (userGroups.contains(AuthRole.ROLE_AP_ADMIN)) {
            simpleGrantedAuthority = new SimpleGrantedAuthority(AuthRole.ROLE_AP_ADMIN.name());
        } else if (userGroups.contains(AuthRole.ROLE_ADMIN)) {
            simpleGrantedAuthority = new SimpleGrantedAuthority(AuthRole.ROLE_ADMIN.name());
        } else if (userGroups.contains(AuthRole.ROLE_USER)) {
            simpleGrantedAuthority = new SimpleGrantedAuthority(AuthRole.ROLE_USER.name());
        }
        LOG.info("highest role is [{}]", simpleGrantedAuthority != null ? simpleGrantedAuthority : StringUtils.EMPTY);
        return simpleGrantedAuthority;
    }

    protected Domain getFirstDomain(Set<String> domainCodesFromLDAP) {
        if (domibusPropertyProvider.isSingleTenantAware()) {
            LOG.info("assigned single tenancy default domain");
            return DomainService.DEFAULT_DOMAIN;
        }

        final String[] domainCodesFromLDAPArray = domainCodesFromLDAP.toArray(new String[0]);
        Domain defaultDomain = domainService.getDomains().stream()
                .filter(domain -> Strings.CS.equalsAny(domain.getCode(), domainCodesFromLDAPArray))
                .findFirst()
                .orElse(null);
        LOG.info("assigned multitenancy default domain is [{}]", defaultDomain);
        return defaultDomain;
    }

    protected Set<String> getAvailableDomainCodes(Set<String> domainCodesFromLDAP, GrantedAuthority highestAuthority) {
        if (domibusPropertyProvider.isMultiTenantAware() && hasSuperAdminUserPrivilege(highestAuthority)) {
            LOG.info("Adding all available domain codes to the super admin user in multitenancy");
            return domainService.getDomains()
                    .stream()
                    .map(Domain::getCode)
                    .collect(Collectors.toSet());
        }

        final String[] domainCodesFromLDAPArray = domainCodesFromLDAP.toArray(new String[0]);
        Set<String> availableDomainCodes = domainService.getDomains().stream()
                .map(Domain::getCode)
                .filter(code -> Strings.CS.equalsAny(code, domainCodesFromLDAPArray))
                .collect(Collectors.toSet());

        LOG.info("userDetail availableDomainCodes={}", availableDomainCodes);
        return availableDomainCodes;
    }

    protected List<GrantedAuthority> validateHighestAuthority(GrantedAuthority applicableAuthority, Domain domain) {
        List<GrantedAuthority> authorities = Collections.emptyList();
        if (applicableAuthority != null) {
            if (hasSuperAdminUserPrivilege(applicableAuthority)) {
                if (domibusPropertyProvider.isMultiTenantAware()) {
                    //we set the groups only if the privilege is that of a super admin user in a multitenancy scenario
                    LOG.debug("granted role is [{}]", applicableAuthority.getAuthority());
                    authorities = Collections.singletonList(applicableAuthority);
                } else {
                    LOG.warn("User has the super admin role but Domibus is not currently running in multitenancy mode");
                }
            } else if (domain != null) {
                //we set the groups only if the LDAP groups are mapping on both privileges and domain code
                LOG.debug("granted role is [{}]", applicableAuthority.getAuthority());
                authorities = Collections.singletonList(applicableAuthority);
            }
        }
        LOG.info("userDetail authorities={}", authorities);
        return authorities;
    }

    private String getDomainCode(Domain domain) {
        //for multitenancy we still set domain to DEFAULT even if there is no matching LDAP group
        final String domainCode = domain != null ? domain.getCode() : DomainService.DEFAULT_DOMAIN.getCode();
        LOG.info("createUserDetails - domain code set to [{}]", domainCode);
        return domainCode;
    }

    private boolean hasSuperAdminUserPrivilege(GrantedAuthority grantedAuthority) {
        return grantedAuthority != null && Strings.CS.equals(grantedAuthority.getAuthority(), AuthRole.ROLE_AP_ADMIN.name());
    }

    /**
     * @return Map of Domibus user roles and LDAP EU Login groups
     */
    protected Map<String, AuthRole> retrieveUserRoleMappings() {
        final Map<String, String> userRoleMappings = domibusPropertyProvider.getSemicolonSeparatedPropertyValuesMap(DOMIBUS_SSO_CAS_MAPPINGS_USER_ROLES);
        if (userRoleMappings.isEmpty()) {
            throw new IllegalArgumentException("Domibus user role mappings to LDAP groups could not be empty");
        }
        LOG.debug("reading user role mappings property [{}] = [{}]", DOMIBUS_SSO_CAS_MAPPINGS_USER_ROLES, userRoleMappings);

        return new HashMap<>(userRoleMappings) // make it mutable
                .entrySet().parallelStream()
                .collect(Collectors.toUnmodifiableMap(
                        Map.Entry::getKey, // keep the same keys
                        entry -> AuthRole.valueOf(entry.getValue())));
    }

    /**
     * @return Map of Domibus domains and LDAP EU Login groups
     */
    protected Map<String, String> retrieveDomainMappings() {
        final Map<String, String> domainMappings = domibusPropertyProvider.getSemicolonSeparatedPropertyValuesMap(DOMIBUS_SSO_CAS_MAPPINGS_DOMAINS);
        if (domainMappings.isEmpty()) {
            throw new IllegalArgumentException("Domibus domain mappings to LDAP groups could not be empty");
        }
        LOG.debug("reading domain mappings property [{}] = [{}]", DOMIBUS_SSO_CAS_MAPPINGS_DOMAINS, domainMappings);

        return domainMappings;
    }

    private void validateDomains(DomibusUserDetails userDetails) {
        if (CollectionUtils.isEmpty(userDetails.getAvailableDomainCodes())) {
            throw new AtLeastOneDomainException();
        }
    }
}
