package eu.domibus.tomcat.security;

import eu.domibus.api.security.DomibusUserDetails;
import eu.domibus.web.security.AuthenticationService;
import eu.domibus.web.security.AuthenticationServiceBase;

/**
 * Dummy implementation for CAS of {@link AuthenticationService}.
 *
 * @author Sebastian-Ion TINCU
 * @since 5.2
 */
public class DomibusCasAuthenticationServiceImpl extends AuthenticationServiceBase implements AuthenticationService {

    @Override
    public DomibusUserDetails authenticate(String username, String password, String domain) {
        return null;
    }

}
