package com.datingapp.backend.security;

import com.datingapp.backend.enums.Role;
import com.datingapp.backend.support.MySqlTestcontainersConfig;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A request opens one database transaction, the one of its service. Checking the access token used to open another
 * for every request. Counted by MySQL itself.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MySqlTestcontainersConfig.class)
class RequestTransactionsIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtUtil jwtUtil;

    @Test
    void anAuthenticatedRequestUsesOneTransaction() throws Exception {
        jdbc.update("""
            INSERT INTO users (username, email, password, birth_date, approved, banned, confirmed, personality_score, role, location_point)
            VALUES ('one_tx', 'one.tx@soulm.test', 'hash', '1990-01-01', b'1', b'0', b'0', 0, 'USER', ST_SRID(POINT(28.97, 41.00), 4326))
            """);
        long id = jdbc.queryForObject("SELECT id FROM users WHERE username = 'one_tx'", Long.class);
        String token = jwtUtil.generateJwtToken(new CustomUserDetails(id, "one.tx@soulm.test", "hash", Role.USER, false));
        request(token); // warm up

        // The server counts for everybody, so scheduled jobs of this context may add a few: the quietest round counts.
        int requests = 20;
        long fewest = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++){
            long before = commits();
            for (int i = 0; i < requests; i++){
                request(token);
            }
            fewest = Math.min(fewest, commits() - before);
        }
        assertThat(fewest).isBetween((long) requests, requests + 5L);
    }

    private void request(String token) throws Exception {
        mockMvc.perform(get("/api/users/profile").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    private long commits(){
        Map<String, Object> row = jdbc.queryForMap("SHOW GLOBAL STATUS LIKE 'Com_commit'");
        return Long.parseLong(row.get("Value").toString());
    }
}
