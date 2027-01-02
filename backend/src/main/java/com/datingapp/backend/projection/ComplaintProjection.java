package com.datingapp.backend.projection;

import java.time.LocalDateTime;

/** One row of ComplaintRepository's staff queries. Member columns are null when that member row is gone. */
public interface ComplaintProjection {
    Long getId();
    String getReason();
    LocalDateTime getComplaintDate();
    /** V10: OPEN or RESOLVED. */
    String getStatus();
    LocalDateTime getResolvedAt();
    String getResolvedByType();
    Long getResolvedById();
    String getResolution();
    String getResolutionNote();
    /** V14: PROFILE or CHAT_PHOTO. */
    String getCategory();
    /** V14: the reported chat message (CHAT_PHOTO), or null. */
    Long getMessageId();
    Long getComplainantId();
    String getComplainantUsername();
    String getComplainantFirstName();
    String getComplainantLastName();
    String getComplainantEmail();
    /** The moderation flags, so staff actions from a complaint start from the member's real state. */
    Boolean getComplainantApproved();
    Boolean getComplainantBanned();
    Boolean getComplainantConfirmed();
    Integer getComplainantPersonalityScore();
    String getComplainantImageUrl();
    Long getComplainedId();
    String getComplainedUsername();
    String getComplainedFirstName();
    String getComplainedLastName();
    String getComplainedEmail();
    Boolean getComplainedApproved();
    Boolean getComplainedBanned();
    Boolean getComplainedConfirmed();
    Integer getComplainedPersonalityScore();
    String getComplainedImageUrl();
}
