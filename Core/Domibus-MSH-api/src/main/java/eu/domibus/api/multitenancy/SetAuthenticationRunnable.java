package eu.domibus.api.multitenancy;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Sets the current authentication context on the thread
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
public class SetAuthenticationRunnable implements Runnable {

    protected Authentication currentAuthentication;

    public SetAuthenticationRunnable(Authentication currentAuthentication) {
        this.currentAuthentication = currentAuthentication;
    }

    @Override
    public void run() {
        SecurityContextHolder.getContext().setAuthentication(currentAuthentication);
    }
}
