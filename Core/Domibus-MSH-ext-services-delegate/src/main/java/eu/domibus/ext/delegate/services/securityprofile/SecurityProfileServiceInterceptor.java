package eu.domibus.ext.delegate.services.securityprofile;

import eu.domibus.ext.delegate.services.interceptor.ServiceInterceptor;
import eu.domibus.ext.exceptions.SecurityProfileExtException;
import eu.domibus.ext.exceptions.TrustedListExtException;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 *
 * @author Cosmin Baciu
 * @since 5.2
 */

@Aspect
@Component
public class SecurityProfileServiceInterceptor extends ServiceInterceptor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SecurityProfileServiceInterceptor.class);

    @Around(value = "execution(public * eu.domibus.ext.delegate.services.securityprofile.SecurityProfileExtServiceDelegate.*(..))")
    @Override
    public Object intercept(ProceedingJoinPoint joinPoint) throws Throwable {
        return super.intercept(joinPoint);
    }

    @Override
    public Exception convertCoreException(Exception e) {
        return new SecurityProfileExtException(e);
    }

    @Override
    public DomibusLogger getLogger() {
        return LOG;
    }
}
