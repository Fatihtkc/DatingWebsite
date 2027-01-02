package com.datingapp.backend.service;

import com.datingapp.backend.dto.stats.TeamReportDTO;
import com.datingapp.backend.dto.stats.ActivityReportDTO;
import com.datingapp.backend.dto.stats.UserStatsDTO;

public interface UserStatsService {
    UserStatsDTO getStats();

    /** Members' activity per day over the last {@code days} days, with the totals of the period before. */
    ActivityReportDTO activity(int days);

    /** The moderation queues and who decided how much in the last {@code days} days. */
    TeamReportDTO team(int days);
}
