package eu.domibus.api.security;

import org.springframework.security.core.Authentication;

import jakarta.servlet.http.HttpServletRequest;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
public interface AuthenticationService {

    void authenticate(HttpServletRequest httpRequest) throws AuthenticationException;

    void enforceAuthentication(HttpServletRequest httpRequest) throws AuthenticationException;

    Authentication basicAuthenticate(String user, String password) throws AuthenticationException;

}
