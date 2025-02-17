package eu.domibus.ext.rest;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;

/**
 * Aspect responsible for cleaning the MDC keys before and after a REST call
 *
 * @author François Gautier
 * @since 5.2
 */
@Component
@Aspect
public class MDCCleanRestResourceAspect {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MDCCleanRestResourceAspect.class);

    @Around(value = "execution(public * eu.domibus.ext.rest..*(..)) && @annotation(io.swagger.v3.oas.annotations.Operation)")
    public Object process(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        LOG.debug("Preparing to execute rest method [{}]", method.toString());

        try {
            LOG.clearCustomKeys();
            return joinPoint.proceed();
        } finally {
            LOG.debug("Finished executing rest method [{}]", method.toString());
            LOG.clearCustomKeys();
        }
    }


}