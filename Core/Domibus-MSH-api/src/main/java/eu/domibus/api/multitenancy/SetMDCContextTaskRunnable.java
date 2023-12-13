package eu.domibus.api.multitenancy;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;

import java.util.Map;
import java.util.concurrent.Callable;

/**
 * Wrapper for the Runnable class to be executed. Catches any exception and executes the error handler if defined.
 *
 * @author Cosmin Baciu
 * @since 4.1
 */
public class SetMDCContextTaskRunnable<T> implements Runnable {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SetMDCContextTaskRunnable.class);

    protected Runnable runnable;

    protected Map<String, String> copyOfContextMap;

    public SetMDCContextTaskRunnable() {
        this.copyOfContextMap = LOG.getCopyOfContextMap();
    }

    @Override
    public void run() {
        T res = null;
        if (copyOfContextMap != null) {
            LOG.trace("Setting MDC context map");
            LOG.setContextMap(copyOfContextMap);
            LOG.trace("Finished setting MDC context map");
        }

        LOG.trace("Start executing task");
        runnable.run();
        LOG.trace("Finished executing task");
    }
}
