package eu.domibus.logging.api;


import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.Marker;
import org.slf4j.ext.LoggerWrapper;
import org.slf4j.spi.LocationAwareLogger;

import java.util.Map;
import java.util.Set;

/**
 * A custom SLF4J logger specialized in logging using message codes.
 * It uses custom {@link MDC} methods in order to add a prefix to each MDC key in order to differentiate the Domibus key from keys used by third parties
 *
 * @author Cosmin Baciu
 * @since 3.3
 */
public class CategoryLogger extends LoggerWrapper implements Logger, MDCAccessor {

    private static final Logger LOG = LoggerFactory.getLogger(CategoryLogger.class);

    protected MessageConverter messageConverter;
    protected String mdcPropertyPrefix;
    protected String fullyQualifiedClassName;

    public CategoryLogger(Logger logger, String fullyQualifiedClassName, MessageConverter messageConverter, String mdcPropertyPrefix) {
        super(logger, LoggerWrapper.class.getName());
        if (messageConverter == null) {
            throw new IllegalArgumentException("MessageConverter cannot be null");
        }
        this.messageConverter = messageConverter;
        this.mdcPropertyPrefix = mdcPropertyPrefix;
        this.fullyQualifiedClassName = fullyQualifiedClassName;
    }

    public void trace(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object... args) {
        if (!logger.isTraceEnabled()) {
            return;
        }

        String formattedMessage = formatMessage(marker, key, t, printStackTrace, args);
        if (printStackTrace) {
            logTrace(marker, formattedMessage, t, args);
        } else {
            logTrace(marker, formattedMessage, null, args);
        }
    }

    protected void logTrace(Marker marker, String formattedMessage, Throwable t, Object[] args) {
        if (instanceofLAL) {
            ((LocationAwareLogger) logger).log(marker, fullyQualifiedClassName, LocationAwareLogger.TRACE_INT, formattedMessage, args, t);
        } else {
            logger.trace(marker, formattedMessage, args);
        }
    }

    public void debug(Marker marker, MessageCode key, Object... args) {
        debug(marker, key, null, args);
    }

    public void debug(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object... args) {
        if (!logger.isDebugEnabled()) {
            return;
        }
        String formattedMessage = formatMessage(marker, key, t, printStackTrace, args);
        if (printStackTrace) {
            logDebug(marker, formattedMessage, t, args);
        } else {
            logDebug(marker, formattedMessage, null, args);
        }
    }

    protected void logDebug(Marker marker, String message, Throwable t, Object... args) {
        if (instanceofLAL) {
            ((LocationAwareLogger) logger).log(marker, fullyQualifiedClassName, LocationAwareLogger.DEBUG_INT, message, args, t);
        } else {
            logger.debug(marker, message, args);
        }
    }

    public void info(Marker marker, MessageCode key, Object... args) {
        info(marker, key, null, args);
    }

    public void info(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object... args) {
        if (!logger.isInfoEnabled()) {
            return;
        }
        String formattedMessage = formatMessage(marker, key, t, printStackTrace, args);

        logInfo(marker, formattedMessage, t, args);

    }

    protected void logInfo(Marker marker, String formattedMessage, Throwable t, Object[] args) {
        if (instanceofLAL) {
            ((LocationAwareLogger) logger).log(marker, fullyQualifiedClassName, LocationAwareLogger.INFO_INT, formattedMessage, args, t);
        } else {
            logger.info(marker, formattedMessage, args);
        }
    }

    public void warn(Marker marker, MessageCode key, Object... args) {
        warn(marker, key, null, args);
    }

    public void warn(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object... args) {
        if (!logger.isWarnEnabled()) {
            return;
        }
        String formattedMessage = formatMessage(marker, key, t, printStackTrace, args);
        if (printStackTrace) {
            logWarn(marker, formattedMessage, t, args);
        } else {
            logWarn(marker, formattedMessage, null, args);
        }
    }

    protected void logWarn(Marker marker, String message, Throwable t, Object[] args) {
        if (instanceofLAL) {
            ((LocationAwareLogger) logger).log(marker, fullyQualifiedClassName, LocationAwareLogger.WARN_INT, message, args, t);
        } else {
            logger.warn(marker, message, args);
        }
    }

    public void error(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object... args) {
        if (!logger.isErrorEnabled()) {
            return;
        }
        String formattedMessage = formatMessage(marker, key, t, printStackTrace, args);
        if (printStackTrace) {
            logError(marker, formattedMessage, t, args);
        } else {
            logError(marker, formattedMessage, null, args);
        }
    }

    protected void logError(Marker marker, String message, Throwable t, Object[] args) {
        if (instanceofLAL) {
            ((LocationAwareLogger) logger).log(marker, fullyQualifiedClassName, LocationAwareLogger.ERROR_INT, message, args, t);
        } else {
            logger.error(marker, message, args);
        }
    }

    protected String formatMessage(Marker marker, MessageCode key, Throwable t, boolean printStackTrace, Object[] args) {
        if (printStackTrace) {
            //No need for a summary of the exception if the stackTrace is printed
            return messageConverter.getMessage(marker, key, args);
        }
        return messageConverter.getMessageWithSummaryThrowable(marker, key, t, args);
    }

    @Override
    public void putMDC(String key, String val) {
        final String mdcKey = getMDCKey(key);
        MDC.put(mdcKey, val);
        LOG.trace("Added key [{}] with value [{}] to MDC", mdcKey, val);
    }

    @Override
    public void removeMDC(String key) {
        final String mdcKey = getMDCKey(key);
        remove(mdcKey);
    }

    private void remove(String mdcKey) {
        MDC.remove(mdcKey);
        LOG.trace("Removed key [{}] from MDC", mdcKey);
    }

    @Override
    public String getMDC(String key) {
        final String mdcKey = getMDCKey(key);
        String val = MDC.get(mdcKey);
        LOG.trace("Found key [{}] with value [{}] in MDC", mdcKey, val);
        return val;
    }

    @Override
    public String getMDCKey(String key) {
        String keyValue = key;
        if (StringUtils.isNotEmpty(mdcPropertyPrefix)) {
            keyValue = mdcPropertyPrefix + keyValue;
        }
        return keyValue;
    }

    @Override
    public void clearCustomKeys() {
        if (mdcPropertyPrefix == null) {
            LOG.trace("No custom keys defined: mdcPropertyPrefix is empty");
            return;
        }

        final Map<String, String> copyOfContextMap = MDC.getCopyOfContextMap();
        if (copyOfContextMap == null) {
            LOG.trace("No MDC keys to clear");
            return;
        }
        final Set<String> keySet = copyOfContextMap.keySet();
        for (String key : keySet) {
            if (StringUtils.startsWith(key, mdcPropertyPrefix)) {
                remove(key);
            }
        }
    }
}
