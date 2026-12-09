package eu.domibus.core.property.env;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pin of the two naming contracts. Both copies must stay identical.
 */
class HarmonyEnvironmentNamesTest {

    @Test
    void foldsDotsDashesCaseAndKeepsExistingUnderscores() {
        assertEquals("HIBERNATE_JDBC_FETCH_SIZE", HarmonyEnvironmentNames.publishedName("hibernate.jdbc.fetch_size"));
        assertEquals("ACTIVEMQ_JMX_AUTHENTICATION", HarmonyEnvironmentNames.publishedName("activeMQ.JMX.authentication"));
        assertEquals("DOMIBUS_UI_PAGES_MESSAGELOGS_COUNTLIMIT",
                HarmonyEnvironmentNames.publishedName("domibus.ui.pages.messageLogs.countLimit"));
        assertEquals("ACTIVEMQ_BROKER_NAME", HarmonyEnvironmentNames.publishedName("activeMQ.broker-name"));
        assertEquals("ALREADY_UPPER", HarmonyEnvironmentNames.publishedName("ALREADY_UPPER"));
    }

    @Test
    void candidatesInPrecedenceOrder() {
        assertEquals(List.of("domibus.ui.pages.messageLogs.countLimit",
                        "domibus_ui_pages_messageLogs_countLimit",
                        "DOMIBUS_UI_PAGES_MESSAGELOGS_COUNTLIMIT"),
                HarmonyEnvironmentNames.candidates("domibus.ui.pages.messageLogs.countLimit"));
    }

    @Test
    void candidatesDeduplicateAnAlreadyUpperKey() {
        assertEquals(List.of("ALREADY_UPPER"), HarmonyEnvironmentNames.candidates("ALREADY_UPPER"));
    }
}
