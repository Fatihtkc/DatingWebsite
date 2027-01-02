package com.datingapp.backend.dto.stats;

import java.time.LocalDate;
import java.util.List;

/**
 * What members did in the last {@code days} days (today included) and in as many days before. Only what still exists is
 * counted: a like taken back, a match ended or a conversation deleted is no longer there.
 */
public record ActivityReportDTO(int days, LocalDate from, long activeMembers, Counts current, Counts previous, List<Day> daily) {

    public record Counts(long signUps, long likes, long matches, long messages) {}

    /** Every day of the period is present, oldest first. */
    public record Day(LocalDate date, long signUps, long likes, long matches, long messages) {}
}
