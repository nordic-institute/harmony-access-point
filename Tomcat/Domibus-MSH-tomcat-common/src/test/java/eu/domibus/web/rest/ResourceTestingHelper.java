package eu.domibus.web.rest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.setup.SharedHttpSessionConfigurer.sharedHttpSession;

@Service
public class ResourceTestingHelper {
    public MockMvc getMockMvc() {
        if (this.mockMvc == null) {
            setUp();
        }
        return mockMvc;
    }

    protected MockMvc mockMvc;

    @Autowired
    WebApplicationContext context;

    private void setUp() {
        setUp(DomibusHttpSessionStrategy.SINGLE_SESSION);
    }

    public void setUp(DomibusHttpSessionStrategy domibusHttpSessionStrategy) {
        final DefaultMockMvcBuilder defaultMockMvcBuilder = MockMvcBuilders.webAppContextSetup(context);
        if (DomibusHttpSessionStrategy.SHARED_SESSION == domibusHttpSessionStrategy) {
            defaultMockMvcBuilder.apply(sharedHttpSession());
        }
        this.mockMvc = defaultMockMvcBuilder
                .apply(springSecurity())
                .build();
    }
}
