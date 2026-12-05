package eu.domibus.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.FileAppender;
import ch.qos.logback.core.pattern.color.ConverterSupplierByClassName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Gabriel Maier
 * @since 5.1
 */
public class DomibusLineOfCallerConverterTest {
    private static final String DOMIBUS_LINE_OF_CALLER_CLASS_NAME = DomibusLineOfCallerConverter.class.getName();
    private static final String PATTERN_RULE_REGISTRY = "PATTERN_RULE_REGISTRY_FOR_SUPPLIERS";
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusLineOfCallerConverterTest.class);

    /**
     * Get an instance of the logger about to be tested,
     * check it has the conversion rule we are testing (i.e. eu.domibus.logging.DomibusLineOfCallerConverter),
     * add to it an appender that stores the output in the logOutputStream in a format that can be parsed in the test method
     * @param loggerName name of the logger to be tested
     * @param logOutputStream buffer where to keep the logger's output
     */
    @SuppressWarnings("unchecked")
    private static void validateConfigurationAndAddAppender(String loggerName, ByteArrayOutputStream logOutputStream) {
        Logger logger = (Logger) LoggerFactory.getLogger(loggerName);
        LoggerContext loggerContext = logger.getLoggerContext();
        assertNotNull(loggerContext);
        Map<String, ConverterSupplierByClassName> conversionRules = (HashMap<String, ConverterSupplierByClassName>) loggerContext.getObject(PATTERN_RULE_REGISTRY);
        assertNotNull(conversionRules);
        Optional<String> conversionWord = conversionRules.entrySet()
                .stream()
                .filter(entry -> DOMIBUS_LINE_OF_CALLER_CLASS_NAME.equals(entry.getValue().get().getClass().getName()))
                .map(Map.Entry::getKey)
                .findFirst();

        assertTrue(conversionWord.isPresent(),
                "The logback config file in the classpath should contain a conversionRule of type " + DOMIBUS_LINE_OF_CALLER_CLASS_NAME);

        addCapturingAppender(logger, logOutputStream, "%classNameConverter;%" + conversionWord.get() + ";%m");
    }

    private static void addCapturingAppender(Logger logger, ByteArrayOutputStream logOutputStream, String encoderPattern) {
        LoggerContext loggerContext = logger.getLoggerContext();
        PatternLayoutEncoder logLayoutEncoder = new PatternLayoutEncoder();
        logLayoutEncoder.setPattern(encoderPattern);
        logLayoutEncoder.setContext(loggerContext);
        logLayoutEncoder.start();
        FileAppender<ILoggingEvent> inMemoryAppender = new FileAppender<>() {
            @Override
            public void setOutputStream(OutputStream outputStream) {
                //prevent the appender from overriding the LOG_OUTPUT_STREAM with the disk stream
                if (outputStream instanceof ByteArrayOutputStream) {
                    super.setOutputStream(outputStream);
                }
            }
        };
        String uniqueString = UUID.randomUUID().toString();
        inMemoryAppender.setFile("target/out" + uniqueString + ".log");
        inMemoryAppender.setName("inMemoryAppender" + uniqueString);
        inMemoryAppender.setContext(loggerContext);
        inMemoryAppender.setEncoder(logLayoutEncoder);
        inMemoryAppender.setImmediateFlush(true);
        inMemoryAppender.setOutputStream(logOutputStream);
        inMemoryAppender.start();
        logger.addAppender(inMemoryAppender);
    }

    @Test
    public void testDomibusLoggerOutput() throws IOException {
        String logOutput;
        int expectedLineNumber;
        try (ByteArrayOutputStream logOutputStream = new ByteArrayOutputStream()) {
            //given
            validateConfigurationAndAddAppender(DomibusLineOfCallerConverterTest.class.getName(), logOutputStream);
            logOutputStream.flush();
            logOutputStream.reset();
            //when
            expectedLineNumber = logTextAndReturnLineNumber();
            logOutput = logOutputStream.toString();
        }
        //then
        assertFalse(logOutput.isEmpty(), "Expected a log message in the output stream");
        assertOutputIsCorrect(logOutput, expectedLineNumber, getClass().getName());
    }

    @Test
    public void testNotProxyLoggerOutput() throws IOException {
        String logOutput;
        int expectedLineNumber;
        try (ByteArrayOutputStream logOutputStream = new ByteArrayOutputStream()) {
            //given
            validateConfigurationAndAddAppender(ClassWithNonDomibusLogger.class.getName(), logOutputStream);
            logOutputStream.flush();
            logOutputStream.reset();
            //when
            expectedLineNumber = new ClassWithNonDomibusLogger().logTextAndReturnLineNumber();
            logOutput = logOutputStream.toString();
        }
        //then
        assertFalse(logOutput.isEmpty(), "Expected a log message in the output stream");
        assertOutputIsCorrect(logOutput, expectedLineNumber, ClassWithNonDomibusLogger.class.getName());
    }

    private void assertOutputIsCorrect(String logOutput, int expectedLineNumber, String expectedClassName) {
        String[] tokens = logOutput.split(";");
        assertEquals(expectedClassName, tokens[0], "Expecting class name " + expectedClassName + " but actual class name was " + tokens[0]);
        assertEquals(String.valueOf(expectedLineNumber), tokens[1]);
    }

    private int logTextAndReturnLineNumber() {
        int currentLine;
        // do not split this line because in this test we check that
        // the line number from Throwable is equal with the line number of the LOG.info
        LOG.info("Expecting line number {}", currentLine = new Throwable().getStackTrace()[0].getLineNumber());
        return currentLine;
    }

    private static class ClassWithNonDomibusLogger {
        private static final Logger NON_DOMIBUS_LOG = (Logger) LoggerFactory.getLogger(ClassWithNonDomibusLogger.class);

        public int logTextAndReturnLineNumber() {
            int currentLine;
            // do not split this line because in this test we check that
            // the line number from Throwable is equal with the line number of the LOG.info
            NON_DOMIBUS_LOG.info("Expecting line number {}", currentLine = new Throwable().getStackTrace()[0].getLineNumber());
            return currentLine;
        }
    }
}
