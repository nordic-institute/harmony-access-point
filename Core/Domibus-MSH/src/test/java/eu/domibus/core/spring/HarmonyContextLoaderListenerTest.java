package eu.domibus.core.spring;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.context.WebApplicationContext;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HarmonyContextLoaderListenerTest {

    private static final String BOOT_FAILURE_MESSAGE =
            "The application context could not be initialized. The Access Point stops so the platform can report the failure.";

    @Mock
    ServletContext servletContext;

    @Mock
    WebApplicationContext rootContext;

    /**
     * A root context already present makes Spring's own loader refuse as its first statement, which
     * is a real refresh-stage failure raised by the framework rather than a stubbed throw.
     */
    @Test
    void aRootContextThatCannotInitializeEndsTheJvmThroughTheBootFailureExit() {
        when(servletContext.getAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE))
                .thenReturn(new Object());

        try (MockedStatic<ShutdownUtils> exit = mockStatic(ShutdownUtils.class)) {
            new HarmonyContextLoaderListener(rootContext, null)
                    .contextInitialized(new ServletContextEvent(servletContext));

            exit.verify(() -> ShutdownUtils.exitOnBootFailure(eq(BOOT_FAILURE_MESSAGE), isA(IllegalStateException.class)));
        }
    }

    @Test
    void aRootContextThatInitializesNeverReachesTheExit() {
        when(servletContext.getAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE))
                .thenReturn(null);

        try (MockedStatic<ShutdownUtils> exit = mockStatic(ShutdownUtils.class)) {
            new HarmonyContextLoaderListener(rootContext, null)
                    .contextInitialized(new ServletContextEvent(servletContext));

            exit.verifyNoInteractions();
        }
    }
}
