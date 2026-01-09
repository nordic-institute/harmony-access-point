package eu.domibus.core.logging.cxf;

import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.ext.logging.event.EventType;
import org.apache.cxf.ext.logging.event.LogEvent;
import org.apache.cxf.helpers.IOUtils;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.Objects;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.*;

@SuppressWarnings("ResultOfMethodCallIgnored")
@ExtendWith(MockitoExtension.class)
public class DomibusLoggingEventHelperImplTest {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusLoggingEventHelperImplTest.class);

    @Mock
    protected LogEvent logEvent;

    @InjectMocks
    private DomibusLoggingEventHelperImpl domibusLoggingEventHelper;

    @Test
    void replaceBodyContent() throws IOException {
        String name = "eu/domibus/logging/payload_notEncrypted.xml";
        String payload = getFileContent(name);

        assertThat(payload, not(containsString("--- Content suppressed ---")));
        assertThat(payload, containsString("<hello>world</hello>"));
        String result = domibusLoggingEventHelper.replaceBodyContent(payload);
        assertThat(result, containsString("--- Content suppressed ---"));
        assertThat(result, not(containsString("<hello>world</hello>")));
    }

    private String getFileContent(String name) throws IOException {
        return IOUtils.toString(
                Objects.requireNonNull(
                        getClass().getClassLoader().getResourceAsStream(
                                name
                        )
                )
        );
    }

    @Test
    void test_stripPayload_SendMessage() throws Exception {
        String payload = getFileContent("eu/domibus/logging/payload_SendMessage.xml");

        // given
        when(logEvent.getType()).thenReturn(EventType.REQ_OUT);
        when(logEvent.getOperationName()).thenReturn("test Invoke");
        when(logEvent.isMultipartContent()).thenReturn(true);
        when(logEvent.getPayload()).thenReturn(payload);

        // when
        long before = System.currentTimeMillis();
        domibusLoggingEventHelper.stripPayload(logEvent);
        LOG.info("Test {}, method {} has spent {} milliseconds",
                "test_stripPayload_SendMessage",
                "stripPayload",
                System.currentTimeMillis() - before);

        // then
        ArgumentCaptor<String> payloadCaptor = ArgumentCaptor.forClass(String.class);
        verify(logEvent).setPayload(payloadCaptor.capture());

        String payloadActual = payloadCaptor.getValue();
        Assertions.assertNotNull(payloadActual);
        Assertions.assertEquals(
                2,
                payloadActual.split(DomibusLoggingEventHelperImpl.CONTENT_TYPE_MARKER).length
        );
    }

    @Test
    void test_stripPayload() {
        // given
        when(logEvent.getOperationName()).thenReturn("test");
        when(logEvent.getType()).thenReturn(EventType.REQ_IN);
        when(logEvent.isMultipartContent()).thenReturn(false); // assuming this corresponds to `result = false`

        // when
        domibusLoggingEventHelper.stripPayload(logEvent);

        // then
        // Verify no interactions with domibusLoggingEventHelper itself
        // (Mockito doesn't track calls to the tested instance itself,
        //  so usually this check is not needed; you mainly verify interactions on mocks)
        verify(logEvent).getOperationName();
        verify(logEvent).isMultipartContent();

        // Verify no more interactions
        verifyNoMoreInteractions(logEvent);
    }

}
