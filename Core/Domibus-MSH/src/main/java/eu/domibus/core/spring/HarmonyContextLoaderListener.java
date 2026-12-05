package eu.domibus.core.spring;

import eu.domibus.core.plugin.classloader.PluginClassLoader;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.ServletContextEvent;

/**
 * Ends the JVM when the root application context cannot be initialized. Tomcat keeps serving a web
 * application whose context failed to start, with a connector that answers and no application
 * behind it, and an orchestrator or a service manager sees a running process. This listener runs
 * once per context, so the exit covers the boot pass and can never fire on a hot refresh. Spring's
 * own error line precedes it.
 */
public class HarmonyContextLoaderListener extends DomibusContextLoaderListener {

    public HarmonyContextLoaderListener(WebApplicationContext context, PluginClassLoader pluginClassLoader) {
        super(context, pluginClassLoader);
    }

    @Override
    public void contextInitialized(ServletContextEvent servletContextEvent) {
        try {
            super.contextInitialized(servletContextEvent);
        } catch (RuntimeException | Error failure) {
            ShutdownUtils.exitOnBootFailure("The application context could not be initialized. The Access Point stops so the platform can report the failure.", failure);
        }
    }
}
