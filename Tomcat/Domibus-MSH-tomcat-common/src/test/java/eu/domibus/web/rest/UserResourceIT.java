package eu.domibus.web.rest;

import com.fasterxml.jackson.core.type.TypeReference;
import eu.domibus.common.CsvUtil;
import eu.domibus.web.rest.ro.UserResponseRO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.transaction.Transactional;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * @author Ionut Breaz
 * @since 5.1
 */

@Transactional
class UserResourceIT extends BaseResourceIT {
    public static final String USER_NEW_PASSWORD = "Test321!21";

    @Autowired
    UserResource userResource;

    @Autowired
    CsvUtil csvUtil;

    @BeforeEach
    public void before() {
        super.setUp();
    }

    @Test
    void testUsersList_Add_Update_Delete_OK() throws Exception {
        // List users
        mockMvc.perform(get("/rest/internal/admin/user/users")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                // since users are not returned in order we need to match them differently
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$.[?(@.userName == \"admin\" && @.roles == \"ROLE_ADMIN\" && @.domain == \"default\")]").exists())
                .andExpect(jsonPath("$.[?(@.userName == \"super\" && @.roles == \"ROLE_AP_ADMIN\")]").exists())
                .andExpect(jsonPath("$.[?(@.userName == \"user\" && @.roles == \"ROLE_USER\" && @.domain == \"default\")]").exists());


        // Add, Update, Delete
        List<UserResponseRO> usersList = Arrays.asList(
                getUserResponseRO("admin", "ROLE_ADMIN", "UPDATED"),
                getUserResponseRO("user", "ROLE_USER", "REMOVED"),
                getUserResponseRO("user2", "ROLE_USER", "NEW"));
        String usersListJson = objectMapper.writeValueAsString(usersList);

        mockMvc.perform(put("/rest/internal/admin/user/users")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(csrfCookie())
                        .content(usersListJson)
                )
                .andExpect(status().is2xxSuccessful());


        // List updated users. The console always sends the deleted filter and "all" is its
        // unset state, so the deleted user stays visible in the response.
        mockMvc.perform(get("/rest/internal/admin/user/users")
                        .with(httpBasic(TEST_ADMIN_USERNAME, USER_NEW_PASSWORD))
                        .param("deleted", "all")
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$.[?(@.userName == \"admin\" && @.roles == \"ROLE_ADMIN\" && @.domain == \"default\" && @.deleted == false)]").exists())
                .andExpect(jsonPath("$.[?(@.userName == \"user\" && @.roles == \"ROLE_USER\" && @.domain == \"default\" && @.deleted == true)]").exists())
                .andExpect(jsonPath("$.[?(@.userName == \"super\" && @.roles == \"ROLE_AP_ADMIN\")]").exists())
                .andExpect(jsonPath("$.[?(@.userName == \"user2\" && @.roles == \"ROLE_USER\" && @.domain == \"default\" && @.deleted == false)]").exists())
                .andReturn();
    }

    @Test
    void testUserRoles_OK() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/admin/user/roles")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        List<String> list = objectMapper.readValue(content, new TypeReference<List<String>>(){});
        assertThat(list, containsInAnyOrder("ROLE_USER", "ROLE_ADMIN", "ROLE_AP_ADMIN"));
    }

    @Test
    void getCsv_OK() throws Exception {
        MvcResult result = mockMvc.perform(get("/rest/internal/admin/user/csv")
                        .contentType("text/html; charset=UTF-8")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful())
                .andExpect(header().exists("Content-Disposition"))
                .andReturn();

        String csv = result.getResponse().getContentAsString();
        Assertions.assertNotNull(csv);

        List<List<String>> csvRecords = csvUtil.getCsvRecords(csv);
        Assertions.assertEquals(4, csvRecords.size());
        List<String> header = csvRecords.get(0);

        List<List<String>> rows = Arrays.asList(csvRecords.get(1), csvRecords.get(2), csvRecords.get(3));
        rows.sort(Comparator.comparing(row -> row.get(0)));
        List<String> adminRow = rows.get(0);
        List<String> userRow = rows.get(2);
        List<String> superRow = rows.get(1);
        Assertions.assertEquals("User Name", header.get(0));
        Assertions.assertEquals("admin", adminRow.get(0));
        Assertions.assertEquals("user", userRow.get(0));
        Assertions.assertEquals("super", superRow.get(0));
        Assertions.assertEquals("Role", header.get(1));
        Assertions.assertEquals("ROLE_ADMIN", adminRow.get(1));
        Assertions.assertEquals("ROLE_USER", userRow.get(1));
        Assertions.assertEquals("ROLE_AP_ADMIN", superRow.get(1));
        Assertions.assertEquals("Active", header.get(3));
        Assertions.assertEquals("true", adminRow.get(3));
        Assertions.assertEquals("true", userRow.get(3));
        Assertions.assertEquals("true", superRow.get(3));
        Assertions.assertEquals("Domain", header.get(4));
        Assertions.assertEquals("blue domain", adminRow.get(4));
        Assertions.assertEquals("blue domain", userRow.get(4));
        Assertions.assertEquals("", superRow.get(4));
    }

    @Test
    void testUpdateUser_DifferentDomain_BadRequest() throws Exception {
        mockMvc.perform(get("/rest/internal/admin/user/users")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                )
                .andExpect(status().is2xxSuccessful());


        // Prepare a NEW user in a different domain than the current one (cross-domain should be rejected)
        UserResponseRO crossDomainUser = new UserResponseRO();
        crossDomainUser.setUserName("cross_domain_user_it");
        crossDomainUser.setEmail("cross_domain_user_it@domain.com");
        crossDomainUser.setPassword(USER_NEW_PASSWORD);
        crossDomainUser.setActive(true);
        crossDomainUser.setSuspended(false);
        // set a different domain than the logged admin domain (e.g. 'red')
        crossDomainUser.setDomain("red");
        crossDomainUser.setAuthorities(Collections.singletonList("ROLE_USER"));
        crossDomainUser.updateRolesField();
        crossDomainUser.setStatus("NEW");

        String payload = objectMapper.writeValueAsString(Arrays.asList(crossDomainUser));

        // Expect error due to cross-domain validation for non-super admins
        MvcResult result = mockMvc.perform(put("/rest/internal/admin/user/users")
                        .with(httpBasic(TEST_ADMIN_USERNAME, TEST_ADMIN_PASSWORD))
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(csrfCookie())
                        .content(payload)
                )
                .andExpect(status().isBadRequest())
                .andReturn();

        // Verify error message details propagated by RequestValidationException through GlobalExceptionHandlerAdvice
        String content = result.getResponse().getContentAsString();
        Assertions.assertNotNull(content);
        Assertions.assertTrue(content.contains("Users can only be managed in the current domain."));
        Assertions.assertTrue(content.contains("requested user domain: 'red'"));
    }

    private UserResponseRO getUserResponseRO(String userName, String role, String status) {
        UserResponseRO userResponseRO = new UserResponseRO();
        userResponseRO.setUserName(userName);
        userResponseRO.setEmail("email@domain.com");
        userResponseRO.setPassword(USER_NEW_PASSWORD);
        userResponseRO.setActive(true);
        userResponseRO.setDomain("default");
        userResponseRO.setAuthorities(Collections.singletonList(role));
        userResponseRO.updateRolesField();
        userResponseRO.setStatus(status);
        return userResponseRO;
    }
}
