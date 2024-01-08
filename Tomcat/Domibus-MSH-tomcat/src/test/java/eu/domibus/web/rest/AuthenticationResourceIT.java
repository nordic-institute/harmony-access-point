package eu.domibus.web.rest;

import eu.domibus.AbstractIT;
import eu.domibus.web.rest.ro.LoginRO;
import eu.domibus.web.rest.ro.UserRO;
import org.junit.Assert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class AuthenticationResourceIT extends AbstractIT {
    private MockMvc mockMvc;

    @Autowired
    AuthenticationResource authenticationResource;

    @Override
    protected void setAuth() {
        //intentionally
    }

    @BeforeEach
    public void setUp() {
        this.mockMvc = MockMvcBuilders.standaloneSetup(authenticationResource)
                .build();
    }

    @Test
    void logOutAndLogIn() throws Exception {
        LoginRO payload = new LoginRO();
        payload.setUsername(TEST_PLUGIN_USERNAME);
        payload.setPassword(TEST_PLUGIN_PASSWORD);

        MvcResult result = mockMvc.perform(post("/rest/public/security/authentication")
                        .content(asJsonString(payload))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        UserRO user = objectMapper.readValue(content, UserRO.class);
        Assert.assertEquals(TEST_PLUGIN_USERNAME, user.getUsername());

        mockMvc.perform(delete("/rest/internal/user/security/authentication")
                        .with(httpBasic(TEST_PLUGIN_USERNAME, TEST_PLUGIN_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();
    }

}
