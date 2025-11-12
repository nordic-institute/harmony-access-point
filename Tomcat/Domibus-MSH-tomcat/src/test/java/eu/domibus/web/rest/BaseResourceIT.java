package eu.domibus.web.rest;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.web.rest.ro.LoginRO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Ion Perpegel
 * @since 5.2
 * Base class for IT test classes that test resources
 */
public class BaseResourceIT extends AbstractTomcatTestIT {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(BaseResourceIT.class);

    protected MockMvc mockMvc;

    @Autowired
    ResourceTestingHelper resourceTestingHelper;

    @Override
    protected void setAuth() {
        //intentionally
    }

    protected void setUp() {
        mockMvc = resourceTestingHelper.getMockMvc();
    }

    protected void setUp(DomibusHttpSessionStrategy domibusHttpSessionStrategy) {
        resourceTestingHelper.setUp(domibusHttpSessionStrategy);
        mockMvc = resourceTestingHelper.getMockMvc();
    }

    protected MvcResult loginWithAdmin() throws Exception {
        return login(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD);
    }

    protected MvcResult login(String userName, String userPass) throws Exception {
        LoginRO payload = new LoginRO();
        payload.setUsername(userName);
        payload.setPassword(userPass);

        MvcResult result = mockMvc.perform(post("/rest/public/security/authentication")
                        .content(asJsonString(payload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
        return result;
    }
}
