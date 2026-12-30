package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

// "test" goes last so its H2 datasource overrides the one from "dev".
@SpringBootTest(properties = "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect")
@AutoConfigureMockMvc
@ActiveProfiles({ "dev", "test" })
class ProductionHardeningDevIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private Environment env;

    @Test
    void should_not_require_starttls_for_mail_in_dev() {
        assertThat(env.getProperty("spring.mail.properties.mail.smtp.starttls.required")).isEqualTo("false");
    }

    @Test
    void should_serve_api_docs_to_anonymous_users_in_dev() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.paths").exists());

        MockHttpServletResponse redirect = mockMvc.perform(get("/swagger-ui.html")).andReturn().getResponse();
        assertThat(redirect.getStatus()).isEqualTo(302);
        String target = redirect.getRedirectedUrl();
        assertThat(target).isNotNull().contains("/swagger-ui/").doesNotContain("login");
        mockMvc.perform(get(target)).andExpect(status().isOk());
    }
}
