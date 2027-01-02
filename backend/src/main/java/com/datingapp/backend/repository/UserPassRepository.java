package com.datingapp.backend.repository;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

/** Who passed on whom (V18): one row for each pair, with the latest time. */
@Repository
@RequiredArgsConstructor
public class UserPassRepository {

    private final JdbcTemplate jdbc;

    public void record(Long passerId, Long passedId, LocalDateTime at){
        jdbc.update("INSERT INTO user_passes (passer_id, passed_id, passed_at) VALUES (?, ?, ?) AS pass "
            + "ON DUPLICATE KEY UPDATE passed_at = pass.passed_at", passerId, passedId, at);
    }

    public void delete(Long passerId, Long passedId){
        jdbc.update("DELETE FROM user_passes WHERE passer_id = ? AND passed_id = ?", passerId, passedId);
    }
}
