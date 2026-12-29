package com.femcoders.tico.entity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivationTokenTest {

    @Test
    void newToken_usedIsFalseByDefault() {
        ActivationToken token = new ActivationToken();

        assertFalse(token.isUsed());
    }

    @Test
    void codeColumn_isWideEnoughForABcryptHash() throws Exception {
        jakarta.persistence.Column column = ActivationToken.class.getDeclaredField("code")
                .getAnnotation(jakarta.persistence.Column.class);

        assertTrue(column.length() >= 60);
    }
}
