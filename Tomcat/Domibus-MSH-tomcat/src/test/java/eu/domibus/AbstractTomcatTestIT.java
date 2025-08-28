package eu.domibus;

import eu.domibus.backendConnector.TestFSPluginMock;
import eu.domibus.backendConnector.TestFSPluginPropertyManager;
import eu.domibus.backendConnector.TestWSPluginMock;
import eu.domibus.backendConnector.TestWSPluginPropertyManager;
import eu.domibus.plugin.BackendConnector;
import eu.domibus.test.AbstractIT;
import eu.domibus.test.common.BackendConnectorMock;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Arrays;
import java.util.List;

public class AbstractTomcatTestIT extends AbstractIT {
    protected static final String CSRF_COOKIE_NAME = "XSRF-TOKEN";
    protected static final String CSRF_HEADER_NAME = "X-XSRF-TOKEN";


    @Autowired
    protected BackendConnectorMock backendConnectorMock;
    
    @Override
    protected List<BackendConnector<?, ?>> getBackendConnectors() {
        return Arrays.asList(backendConnectorMock);
    }

    /**
     * the @Configuration is enabled for ALL tests. Even it's defined in one subclass.
     */
    @Configuration
    static class ContextConfiguration {
        @Bean
        public TestWSPluginMock testWSPluginMock(TestWSPluginPropertyManager testWSPluginPropertyManager) {
            return new TestWSPluginMock(testWSPluginPropertyManager);
        }

        @Bean
        public TestFSPluginMock testWSFsPluginMockPluginMock(TestFSPluginPropertyManager testPluginPropertyManager) {
            return new TestFSPluginMock(testPluginPropertyManager);
        }
    }

    public static RequestPostProcessor csrfCookie() {
        String csrfToken = "csrf-token-" + System.currentTimeMillis();
        return csrfCookie(csrfToken);
    }

    public static RequestPostProcessor csrfCookie(String csrfToken) {
        return request -> {
            request.setCookies(new Cookie(CSRF_COOKIE_NAME, csrfToken));
            request.addHeader(CSRF_HEADER_NAME, csrfToken);
            return request;
        };
    }
}
