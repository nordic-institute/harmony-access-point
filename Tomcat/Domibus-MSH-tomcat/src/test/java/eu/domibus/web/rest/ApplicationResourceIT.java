package eu.domibus.web.rest;

import eu.domibus.web.rest.ro.DomibusInfoRO;
import eu.domibus.web.rest.ro.PasswordPolicyRO;
import eu.domibus.web.rest.ro.SupportTeamInfoRO;
import org.apache.commons.lang3.StringUtils;
import org.hamcrest.CoreMatchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApplicationResourceIT extends BaseResourceIT {

    @BeforeEach
    public void setUp() {
        super.setUp();
        createUser();
    }

    @Test
    void getAppInfo() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/application/info")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        DomibusInfoRO info = objectMapper.readValue(content, DomibusInfoRO.class);
        assertThat(info.getVersion(),  CoreMatchers.containsString("domibus-MSH Version"));
        Assertions.assertFalse(StringUtils.isBlank(info.getVersionNumber()));
    }

    @Test
    void getPasswordPolicy() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/application/passwordPolicy")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        PasswordPolicyRO info = objectMapper.readValue(content, PasswordPolicyRO.class);
        Assertions.assertEquals("^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[~`!@#$%^&+=\\-_<>.,?:;*/()|\\[\\]{}'\"\\\\]).{8,32}$", info.getPattern());
        Assertions.assertEquals("Minimum length: 8 characters;Maximum length: 32 characters;At least one letter in lowercase;At least one letter in uppercase;At least one digit;At least one special character$", info.getValidationMessage());
    }

    @Test
    void getPluginPasswordPolicy() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/application/pluginPasswordPolicy")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        PasswordPolicyRO info = objectMapper.readValue(content, PasswordPolicyRO.class);
        Assertions.assertEquals("(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[~`!@#$%^&+=\\-_<>.,?:;*/()|\\[\\]{}'\"\\\\]).{8,32}$", info.getPattern());
        Assertions.assertEquals("Minimum length: 8 characters;Maximum length: 32 characters;At least one letter in lowercase;At least one letter in uppercase;At least one digit;At least one special character", info.getValidationMessage());
    }

    @Test
    void getTitle() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/public/application/title")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("Domibus", objectMapper.readValue(content, String.class));
    }

    @Test
    void getSupportTeam() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/public/application/supportteam")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        SupportTeamInfoRO info = objectMapper.readValue(content, SupportTeamInfoRO.class);
        Assertions.assertEquals("EDELIVERY Support Team", info.getName());
        Assertions.assertEquals("CEF-EDELIVERY-SUPPORT@ec.europa.eu", info.getEmail());
    }

    @Test
    void getMultitenancy() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/user/application/multitenancy")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("true", content);
    }

    @Test
    void getExtAuthProviderEnabled() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/public/application/extauthproviderenabled")
                        .with(httpBasic(TEST_ROLE_USER_USERNAME, TEST_ROLE_USER_PASSWORD))
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        Assertions.assertEquals("false", content);
    }
}
