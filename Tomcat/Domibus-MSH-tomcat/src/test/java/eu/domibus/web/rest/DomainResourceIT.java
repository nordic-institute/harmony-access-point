package eu.domibus.web.rest;

import com.fasterxml.jackson.core.type.TypeReference;
import eu.domibus.AbstractIT;
import eu.domibus.web.rest.ro.DomainRO;
import org.junit.Assert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Transactional
class DomainResourceIT extends BaseResourceIT {
    private MockMvc mockMvc;

    @Autowired
    DomainResource domainResource;

    @Override
    protected void setAuth() {
        //intentionally
    }

    @BeforeEach
    public void setUp() {
        super.setUp();
        this.mockMvc = MockMvcBuilders.standaloneSetup(domainResource).build();
    }

    @Test
    void getDomains() throws Exception {
//        login("user", "123456");
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        MvcResult result = mockMvc.perform(get("/rest/internal/super/domains")
                                .with(httpBasic(TEST_PLUGIN_USERNAME, TEST_PLUGIN_PASSWORD))
                                .with(csrf())
                                .param("active", "true")
                )
                .andExpect(status().is2xxSuccessful())
                .andReturn();

        String content = result.getResponse().getContentAsString();
        List<DomainRO> entries = objectMapper.readValue(content, new TypeReference<List<DomainRO>>() {});
        Assert.assertEquals(2, entries.size());
        Assert.assertEquals("default", entries.get(0).getCode());
        Assert.assertEquals("red", entries.get(1).getCode());
    }

}
