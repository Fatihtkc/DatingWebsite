package com.datingapp.backend.service;

import com.datingapp.backend.dto.LoginRequestDTO;
import com.datingapp.backend.dto.moderator.ModeratorCreateDTO;
import com.datingapp.backend.dto.user.UserCreateDTO;
import com.datingapp.backend.enums.Gender;
import com.datingapp.backend.exception.UniqueConstraintViolationException;
import com.datingapp.backend.support.MySqlIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 6b against MySQL with real commits: the account_emails registry makes an address unique across the
 * three account tables even when a member signup and a staff hire with that address run at the same moment;
 * the registry stays in step with the accounts; and addresses are stored and looked up normalised.
 */
@MySqlIntegrationTest
class AccountEmailRegistryIT {

    private static final String PREFIX = "reg-";

    @Autowired private UserService userService;
    @Autowired private ManagerService managerService;
    @Autowired private LoginService loginService;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void removeTestData(){
        jdbc.update("DELETE FROM refresh_tokens WHERE subject LIKE 'reg-%'");
        jdbc.update("DELETE FROM login_attempts WHERE identifier LIKE 'reg-%'");
        jdbc.update("DELETE FROM email_verifications WHERE email LIKE 'reg-%'");
        jdbc.update("DELETE FROM account_emails WHERE email LIKE 'reg-%'");
        jdbc.update("DELETE FROM users WHERE email LIKE 'reg-%'");
        jdbc.update("DELETE FROM moderators WHERE email LIKE 'reg-%'");
    }

    @Test
    void aMemberSignupAndAStaffHireRacingForOneAddressCannotBothWin() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try{
            for(int round = 0; round < 5; round++){
                String email = PREFIX + "race-" + round + "-" + UUID.randomUUID().toString().substring(0, 6) + "@example.test";
                verified(email);
                CountDownLatch start = new CountDownLatch(1);

                Callable<Boolean> signup = () -> attempt(start, () -> userService.createUser(member(email, "race_" + UUID.randomUUID().toString().substring(0, 8))));
                Callable<Boolean> hire = () -> attempt(start, () -> managerService.hireModerator(moderator(email), null));

                List<Future<Boolean>> results = new ArrayList<>();
                results.add(pool.submit(signup));
                results.add(pool.submit(hire));
                start.countDown();

                int wins = 0;
                for(Future<Boolean> result : results){
                    if(result.get(60, TimeUnit.SECONDS)){
                        wins++;
                    }
                }

                assertThat(wins).as("round %d", round).isEqualTo(1);
                long accounts = count("SELECT COUNT(*) FROM users WHERE email = ?", email)
                    + count("SELECT COUNT(*) FROM moderators WHERE email = ?", email);
                assertThat(accounts).as("round %d: exactly one account owns the address", round).isEqualTo(1);
                assertThat(count("SELECT COUNT(*) FROM account_emails WHERE email = ?", email)).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
        assertRegistryMatchesAccounts();
    }

    @Test
    void addressesAreStoredNormalisedAndLoginAcceptsAnyLetterCase(){
        String typed = "  " + PREFIX.toUpperCase() + "Mixed@Example.TEST ";
        String stored = PREFIX + "mixed@example.test";
        verified(stored);

        userService.createUser(member(typed, "mixed_" + UUID.randomUUID().toString().substring(0, 8)));

        assertThat(count("SELECT COUNT(*) FROM users WHERE BINARY email = ?", stored)).isEqualTo(1);

        LoginRequestDTO login = new LoginRequestDTO();
        login.setEmail(PREFIX.toUpperCase() + "MIXED@example.TEST");
        login.setPassword("Password12345");
        assertThat(loginService.login(login, "203.0.113.9", null).session().getToken()).isNotBlank();

        // Signup and login each issued a session; every one carries the normalised address.
        assertThat(count("SELECT COUNT(*) FROM refresh_tokens WHERE BINARY subject = ?", stored)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM refresh_tokens WHERE subject = ? AND NOT (BINARY subject = ?)", stored, stored))
            .as("no session with another letter case").isZero();
        assertRegistryMatchesAccounts();
    }

    @Test
    void deletingAnAccountFreesItsAddress(){
        String email = PREFIX + "freed@example.test";
        verified(email);
        userService.createUser(member(email, "freed_" + UUID.randomUUID().toString().substring(0, 8)));
        Long id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);

        userService.deleteUser(id, "Password12345");

        assertThat(count("SELECT COUNT(*) FROM account_emails WHERE email = ?", email)).isZero();
        // ...so a staff account can now take it.
        managerService.hireModerator(moderator(email), null);
        assertRegistryMatchesAccounts();
    }

    /** Every test account has exactly its registry row, and no registry row lacks an account. */
    private void assertRegistryMatchesAccounts(){
        String accounts = """
            SELECT email, 'USER' AS t, id FROM users WHERE email LIKE 'reg-%'
            UNION ALL SELECT email, 'MODERATOR', id FROM moderators WHERE email LIKE 'reg-%'
            UNION ALL SELECT email, 'MANAGER', id FROM managers WHERE email LIKE 'reg-%'
            """;
        assertThat(count("SELECT COUNT(*) FROM (" + accounts + ") a WHERE NOT EXISTS (SELECT 1 FROM account_emails r"
                + " WHERE r.email = a.email COLLATE utf8mb4_bin AND r.account_type = a.t AND r.account_id = a.id)"))
            .as("accounts without a registry row").isZero();
        assertThat(count("SELECT COUNT(*) FROM account_emails r WHERE r.email LIKE 'reg-%' AND NOT EXISTS (SELECT 1 FROM ("
                + accounts + ") a WHERE r.email = a.email COLLATE utf8mb4_bin AND r.account_type = a.t AND r.account_id = a.id)"))
            .as("registry rows without an account").isZero();
    }

    private static boolean attempt(CountDownLatch start, Runnable action) throws InterruptedException {
        start.await();
        try{
            action.run();
            return true;
        } catch(UniqueConstraintViolationException e){
            return false;
        }
    }

    private void verified(String email){
        // Java's clock, as the application writes it: the container's NOW() runs in UTC, the JVM in local time.
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        jdbc.update("INSERT INTO email_verifications (email, verified_at, expires_at) VALUES (?, ?, ?)", email, now, now.plusMinutes(15));
    }

    private static UserCreateDTO member(String email, String username){
        UserCreateDTO dto = new UserCreateDTO();
        dto.setEmail(email);
        dto.setUsername(username);
        dto.setFirstName("Reg");
        dto.setLastName("Member");
        dto.setPassword("Password12345");
        dto.setGender(Gender.FEMALE);
        dto.setBirthDate(LocalDate.of(1990, 5, 17));
        dto.setLatitude(41.0);
        dto.setLongitude(29.0);
        return dto;
    }

    private static ModeratorCreateDTO moderator(String email){
        ModeratorCreateDTO dto = new ModeratorCreateDTO();
        dto.setEmail(email);
        dto.setFirstName("Reg");
        dto.setLastName("Staff");
        dto.setPassword("Password12345");
        dto.setPhone("+90-" + UUID.randomUUID().toString().substring(0, 10));
        return dto;
    }

    private long count(String sql, Object... args){
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
