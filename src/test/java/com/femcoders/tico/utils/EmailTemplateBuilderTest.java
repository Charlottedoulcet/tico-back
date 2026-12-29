package com.femcoders.tico.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class EmailTemplateBuilderTest {

    private static final String FRONTEND = "http://localhost:5173";

    private EmailTemplateBuilder builder;

    @BeforeEach
    void setUp() {
        builder = new EmailTemplateBuilder();
        ReflectionTestUtils.setField(builder, "frontendUrl", FRONTEND);
    }

    private static String queryOf(String url) {
        int q = url.indexOf('?');
        assertTrue(q >= 0, "link has no query string: " + url);
        return url.substring(q + 1);
    }

    private static String decodedEmail(String url) {
        String query = queryOf(url);
        assertFalse(query.contains("&"), "unexpected extra parameter: " + url);
        assertTrue(query.startsWith("email="), "query must start with email=: " + url);
        return URLDecoder.decode(query.substring("email=".length()), StandardCharsets.UTF_8);
    }

    @Test
    void should_encode_plus_when_email_has_plus_in_activation_link() {
        String link = builder.activationLink("user+tag@example.com");

        assertEquals("user+tag@example.com", decodedEmail(link));
        assertTrue(link.contains("%2B"));
        assertFalse(queryOf(link).contains("+"));
    }

    @Test
    void should_encode_plus_when_email_has_plus_in_reset_link() {
        String link = builder.resetLink("user+tag@example.com");

        assertTrue(link.startsWith(FRONTEND + "/reset-password?email="));
        assertEquals("user+tag@example.com", decodedEmail(link));
        assertTrue(link.contains("%2B"));
        assertFalse(queryOf(link).contains("+"));
    }

    @Test
    void should_keep_single_email_param_when_email_has_reserved_characters() {
        String email = "a&b=c#d%e?@x.com";

        for (String link : new String[] {builder.activationLink(email), builder.resetLink(email)}) {
            assertFalse(link.contains("#"));
            assertEquals(1, link.split("\\?", -1).length - 1);
            assertEquals(email, decodedEmail(link));
        }
    }

    @Test
    void should_keep_plain_email_when_email_has_no_special_characters() {
        String activation = builder.activationLink("user@example.com");
        String reset = builder.resetLink("user@example.com");

        assertTrue(activation.startsWith(FRONTEND + "/activation?email="));
        assertTrue(reset.startsWith(FRONTEND + "/reset-password?email="));
        assertEquals("user@example.com", decodedEmail(activation));
        assertEquals("user@example.com", decodedEmail(reset));
    }

    @Test
    void should_decode_to_same_email_when_email_is_non_ascii() {
        String email = "usuário@example.com";

        assertEquals(email, decodedEmail(builder.activationLink(email)));
        assertEquals(email, decodedEmail(builder.resetLink(email)));
    }

    @Test
    void should_not_break_href_when_email_has_quote_or_space() {
        String email = "o'brien <a b>@example.com";

        for (String link : new String[] {builder.activationLink(email), builder.resetLink(email)}) {
            assertFalse(link.contains("'"));
            assertFalse(link.contains("<"));
            assertFalse(link.contains(">"));
            assertFalse(link.contains(" "));
            assertTrue(link.contains("%27"));
            assertEquals(email, decodedEmail(link));
        }
    }
}
