package eu.domibus.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.CoreConstants;

public class DomibusClassNameOfCallerConverter extends ClassicConverter {
    public static final String LOGGER_FACTORY_CLASS_NAME = DomibusLoggerFactory.class.getName();

    @Override
    public String convert(ILoggingEvent event) {
        //because the DomibusLoggers are proxies over actual Loggers we can get incorrect line numbers (negative values)
        //we need to exclude the first few levels of the caller stack to get to the actual invocation of the logger method
        StackTraceElement[] callerStack = event.getCallerData();
        if (callerStack == null || callerStack.length == 0) {
            return CoreConstants.NA;
        }
        for (int i = 0; i < callerStack.length; i++) {
            int indexOfMethodCallingTheProxy = i + 2;
            if (callerStack[i].getClassName().startsWith(LOGGER_FACTORY_CLASS_NAME)
                    && indexOfMethodCallingTheProxy < callerStack.length) {
                return callerStack[indexOfMethodCallingTheProxy].getClassName();
            }
        }
        return callerStack[0].getClassName();
    }
}
