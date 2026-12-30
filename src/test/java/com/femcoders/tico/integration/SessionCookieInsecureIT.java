package com.femcoders.tico.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.UserRole;
import com.femcoders.tico.repository.UserRepository;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "app.session.cookie.secure=false" })
@AutoConfigureMockMvc
@Transactional
@ActiveProfiles("test")
class SessionCookieInsecureIT {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void should_omit_secure_attribute_when_property_is_false() throws Exception {
        User user = new User();
        user.setName("Test User");
        user.setEmail("ins@test.com");
        user.setPasswordHash(passwordEncoder.encode("Password1!"));
        user.setIsActive(true);
        user.getRoles().add(UserRole.EMPLOYEE);
        userRepository.save(user);

        var res = mockMvc.perform(post("/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"ins@test.com\",\"password\":\"Password1!\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();

        String cookie = res.getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("tico_session=")).findFirst().orElse(null);
        assertThat(cookie).isNotNull().contains("HttpOnly").doesNotContain("Secure");
    }
}
