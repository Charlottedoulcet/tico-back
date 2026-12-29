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
    void should_return_stars_when_email_has_no_local_part() {
        assertEquals("***", EmailMaskingUtils.maskEmail("@test.com"));
    }

    @Test
    void should_mask_addresses_and_keep_class_names_when_describing_a_cause_chain() {
        Exception failure = new RuntimeException("send failed",
                new IllegalStateException("rejected user@test.com: mailbox full"));

        String described = EmailMaskingUtils.describeCause(failure);

        assertEquals("RuntimeException: send failed <- IllegalStateException: rejected u***@test.com: mailbox full",
                described);
    }

    @Test
    void should_show_only_class_name_when_exception_has_no_message() {
        assertEquals("IllegalStateException", EmailMaskingUtils.describeCause(new IllegalStateException()));
    }

    @Test
    void should_return_stars_when_email_has_no_at_sign() {
        assertEquals("***", EmailMaskingUtils.maskEmail("not-an-email"));
    }

    @Test
    void should_mask_quoted_local_part_when_describing_a_cause() {
        Exception failure = new RuntimeException("rejected \"user name\"@test.com: mailbox full");

        assertEquals("RuntimeException: rejected \"***@test.com: mailbox full",
                EmailMaskingUtils.describeCause(failure));
    }

    @Test
    void should_mask_known_recipient_in_nested_causes_when_it_is_quoted() {
        Exception failure = new RuntimeException("send failed",
                new IllegalStateException("550 5.1.1 <\"user name\"@test.com> unknown"));

        String described = EmailMaskingUtils.describeCause(failure, "\"user name\"@test.com");

        assertEquals("RuntimeException: send failed <- IllegalStateException: 550 5.1.1 <\"***@test.com> unknown",
                described);
    }
}
