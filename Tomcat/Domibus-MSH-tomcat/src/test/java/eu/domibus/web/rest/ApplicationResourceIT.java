package eu.domibus.web.rest;

import com.fasterxml.jackson.core.type.TypeReference;
import eu.domibus.AbstractIT;
import eu.domibus.web.rest.ro.DomibusInfoRO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class ApplicationResourceIT extends BaseResourceIT {
    private MockMvc mockMvc;

    @Autowired
    ApplicationResource applicationResource;

    @Override
    protected void setAuth() {
        //intentionally
    }

    @BeforeEach
    public void setUp() {
        super.setUp();
        this.mockMvc = MockMvcBuilders.standaloneSetup(applicationResource).build();
    }

    @Test
    void getAppInfo() throws Exception {
        logout();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
//        login("user", "123456");
        MvcResult result = mockMvc.perform(get("/rest/internal/user/application/info")
                        .with(csrf())
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        DomibusInfoRO info = objectMapper.readValue(content, new TypeReference<DomibusInfoRO>() {});
    }

}
