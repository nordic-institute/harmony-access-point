package eu.domibus.web.rest;

import eu.domibus.AbstractIT;
import eu.domibus.web.rest.ro.LoginRO;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * @author Ion Perpegel
 * @since 5.2
 * Base class for IT test classes that test resources
 */
@Transactional
class BaseResourceIT extends AbstractIT {
    private MockMvc authMockMvc;

    @Autowired
    protected AuthenticationResource authenticationResource;

    @Override
    protected void setAuth() {
        //intentionally
    }

    protected void setUp() {
        authMockMvc = MockMvcBuilders.standaloneSetup(authenticationResource).build();
    }

    protected MvcResult loginWithAdmin() throws Exception {
        return login(TEST_PLUGIN_USERNAME, TEST_PLUGIN_PASSWORD);
    }

    protected MvcResult login(String userName, String userPass) throws Exception {
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(authenticationResource)
                .build();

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

    protected void logout() throws Exception {
        authMockMvc.perform(delete("/rest/internal/user/security/authentication")
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }
}
