package com.femcoders.tico.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EmailMaskingUtilsTest {

    @Test
    void should_keep_first_letter_and_domain_when_email_is_valid() {
        assertEquals("u***@test.com", EmailMaskingUtils.maskEmail("user@test.com"));
    }

    @Test
    void should_return_stars_when_email_is_null() {
        assertEquals("***", EmailMaskingUtils.maskEmail(null));
    }

    @Test
    void should_return_stars_when_email_has_no_at_sign() {
        assertEquals("***", EmailMaskingUtils.maskEmail("not-an-email"));
    }
}
