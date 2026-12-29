package com.femcoders.tico.repository;

import com.femcoders.tico.entity.ActivationToken;
import com.femcoders.tico.entity.User;
import com.femcoders.tico.enums.TokenType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
class ActivationTokenRepositoryTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private ActivationTokenRepository tokenRepository;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setName("Ana García");
        user.setEmail("ana@tico.com");
        user.setPasswordHash("hashed_password");
        em.persist(user);
        em.flush();
    }

    @Test
    void findFirst_whenValidUnusedTokenExists_returnsIt() {
        ActivationToken token = buildToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        em.persist(token);
        em.flush();

        Optional<ActivationToken> result = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION);

        assertTrue(result.isPresent());
        assertEquals("ABC123", result.get().getCode());
    }

    @Test
    void findFirst_whenTokenIsUsed_returnsEmpty() {
        ActivationToken token = buildToken(user, "ABC123", TokenType.ACTIVATION, true, LocalDateTime.now().plusMinutes(20));
        em.persist(token);
        em.flush();

        Optional<ActivationToken> result = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.ACTIVATION);

        assertFalse(result.isPresent());
    }

    @Test
    void findFirst_whenTypeDoesNotMatch_returnsEmpty() {
        ActivationToken token = buildToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        em.persist(token);
        em.flush();

        Optional<ActivationToken> result = tokenRepository
                .findFirstByUserEmailAndTypeAndUsedFalseOrderByCreatedAtDesc("ana@tico.com", TokenType.RESET);

        assertFalse(result.isPresent());
    }


    @Test
    void invalidatePendingTokens_setsAllActiveTokensAsUsed() {
        ActivationToken token1 = buildToken(user, "TOKEN1", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        ActivationToken token2 = buildToken(user, "TOKEN2", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(30));
        em.persist(token1);
        em.persist(token2);
        em.flush();

        tokenRepository.invalidatePendingTokens(user.getId(), TokenType.ACTIVATION);
        em.clear();

        ActivationToken updated1 = em.find(ActivationToken.class, token1.getId());
        ActivationToken updated2 = em.find(ActivationToken.class, token2.getId());
        assertTrue(updated1.isUsed());
        assertTrue(updated2.isUsed());
    }

    @Test
    void invalidatePendingTokens_doesNotAffectOtherUsersTokens() {
        User otherUser = new User();
        otherUser.setName("Carlos");
        otherUser.setEmail("carlos@tico.com");
        otherUser.setPasswordHash("hashed");
        em.persist(otherUser);

        ActivationToken anaToken    = buildToken(user,      "ANA111", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        ActivationToken carlosToken = buildToken(otherUser, "CAR111", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        em.persist(anaToken);
        em.persist(carlosToken);
        em.flush();

        tokenRepository.invalidatePendingTokens(user.getId(), TokenType.ACTIVATION);
        em.clear();

        ActivationToken updatedCarlos = em.find(ActivationToken.class, carlosToken.getId());
        assertFalse(updatedCarlos.isUsed());
    }


    @Test
    void deleteUsedOrExpired_deletesUsedAndExpiredRowsAndKeepsPendingOnes() {
        ActivationToken usedToken    = buildToken(user, "USED11", TokenType.ACTIVATION, true,  LocalDateTime.now().plusMinutes(20));
        ActivationToken expiredToken = buildToken(user, "EXPIR1", TokenType.ACTIVATION, false, LocalDateTime.now().minusMinutes(1));
        ActivationToken validToken   = buildToken(user, "VALID1", TokenType.RESET,      false, LocalDateTime.now().plusMinutes(20));
        em.persist(usedToken);
        em.persist(expiredToken);
        em.persist(validToken);
        em.flush();

        int deleted = tokenRepository.deleteUsedOrExpired(LocalDateTime.now());
        em.clear();

        assertEquals(2, deleted);
        assertNull(em.find(ActivationToken.class, usedToken.getId()));
        assertNull(em.find(ActivationToken.class, expiredToken.getId()));
        assertNotNull(em.find(ActivationToken.class, validToken.getId()));
    }

    @Test
    void migrationV5_deletesOldPlainCodesAndAllowsAHashInTheColumn() throws Exception {
        flyway("4").migrate();
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(MIGRATION_DB, "sa", "");
                java.sql.Statement st = c.createStatement()) {
            st.execute("insert into users (is_active, created_at, email, name, password_hash) "
                    + "values (false, now(), 'old@tico.com', 'Old', 'hash')");
            st.execute("insert into activation_tokens (used, code, created_at, expires_at, user_id, type) "
                    + "values (false, 'OLD123', now(), now(), 1, 'ACTIVATION')");

            flyway("5").migrate();

            try (java.sql.ResultSet rs = st.executeQuery("select count(*) from activation_tokens")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
            String hash = "$2a$10$" + "a".repeat(53);
            st.execute("insert into activation_tokens (used, code, created_at, expires_at, user_id, type, failed_attempts) "
                    + "values (false, '" + hash + "', now(), now(), 1, 'ACTIVATION', 0)");
        } finally {
            flyway("5").clean();
        }
    }

    @Test
    void save_newToken_hasZeroFailedAttempts() {
        ActivationToken token = buildToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        em.persist(token);
        em.flush();
        em.clear();

        ActivationToken found = em.find(ActivationToken.class, token.getId());

        assertEquals(0, found.getFailedAttempts());
    }

    @Test
    void save_updatedFailedAttempts_arePersisted() {
        ActivationToken token = buildToken(user, "ABC123", TokenType.ACTIVATION, false, LocalDateTime.now().plusMinutes(20));
        em.persist(token);
        em.flush();

        token.setFailedAttempts(3);
        tokenRepository.save(token);
        em.flush();
        em.clear();

        ActivationToken found = em.find(ActivationToken.class, token.getId());
        assertEquals(3, found.getFailedAttempts());
    }

    @Test
    void migrationV2_givesZeroFailedAttemptsToExistingRowsAndAddsCheck() throws Exception {
        org.flywaydb.core.Flyway v1 = flyway("1");
        v1.migrate();
        try (java.sql.Connection c = java.sql.DriverManager.getConnection(MIGRATION_DB, "sa", "");
                java.sql.Statement st = c.createStatement()) {
            st.execute("insert into users (is_active, created_at, email, name, password_hash) "
                    + "values (false, now(), 'old@tico.com', 'Old', 'hash')");
            st.execute("insert into activation_tokens (used, code, created_at, expires_at, user_id, type) "
                    + "values (false, 'OLD123', now(), now(), 1, 'ACTIVATION')");

            flyway("2").migrate();

            try (java.sql.ResultSet rs = st.executeQuery("select failed_attempts from activation_tokens")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
            assertThrows(java.sql.SQLException.class, () -> st.execute(
                    "insert into activation_tokens (used, code, created_at, expires_at, user_id, type, failed_attempts) "
                            + "values (false, 'NEG123', now(), now(), 1, 'ACTIVATION', -1)"));
        } finally {
            flyway("2").clean();
        }
    }

    private static final String MIGRATION_DB = "jdbc:h2:mem:migration_test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1";

    private org.flywaydb.core.Flyway flyway(String target) {
        return org.flywaydb.core.Flyway.configure()
                .dataSource(MIGRATION_DB, "sa", "")
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .target(target)
                .load();
    }

    private ActivationToken buildToken(User owner, String code, TokenType type, boolean used, LocalDateTime expiresAt) {
        ActivationToken token = new ActivationToken();
        token.setUser(owner);
        token.setCode(code);
        token.setType(type);
        token.setUsed(used);
        token.setExpiresAt(expiresAt);
        return token;
    }
}
