package com.datingapp.backend.dto.stats;

import com.datingapp.backend.enums.Role;

import java.time.LocalDateTime;
import java.util.List;

/** What is waiting for the moderators, how long decisions took, and who made them in the last {@code days} days. */
public record TeamReportDTO(int days, List<Queue> queues, List<Member> staff) {

    public enum QueueType { MEMBERS, PHOTOS, VERIFICATIONS, COMPLAINTS, APPEALS }

    /**
     * {@code oldestSince} and {@code medianMinutes} (arrival to decision, for decisions of the period) are null when nothing
     * is waiting, nothing was decided, or the arrival is not known (accounts and photos from before V20).
     */
    public record Queue(QueueType type, long waiting, LocalDateTime oldestSince, Long medianMinutes) {}

    /** {@code name} is null when the account is gone. */
    public record Member(Role type, Long id, String name, long members, long photos, long verifications, long complaints, long appeals, long total) {}
}
