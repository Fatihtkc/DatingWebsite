package com.datingapp.backend.dto.complaint;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

import com.datingapp.backend.dto.ImageDTO;
import com.datingapp.backend.dto.user.UserAdminDTO;

@Data
@NoArgsConstructor
public class ComplaintDTO {
    private Long id;
    private UserAdminDTO complainant;
    private UserAdminDTO complained;
    private String reason;
    private LocalDateTime complaintDate;
    /** Every evidence image (F11), in upload order; staff only (MediaController). */
    private List<ImageDTO> images;
    /** V10: OPEN or RESOLVED. */
    private com.datingapp.backend.enums.ComplaintStatus status;
    private LocalDateTime resolvedAt;
    /** MODERATOR (or MANAGER) and the id in that table; null while open. */
    private com.datingapp.backend.enums.Role resolvedByType;
    private Long resolvedById;
    /** V17: the outcome. Complaints resolved before V17 have none, only perhaps a note. */
    private com.datingapp.backend.enums.ComplaintResolution resolution;
    private String resolutionNote;
    /** V14: PROFILE (the report form) or CHAT_PHOTO (a reported chat photo; {@code images} holds its copy). */
    private com.datingapp.backend.enums.ComplaintCategory category;
    /** V14: the reported chat message (CHAT_PHOTO only); it may no longer exist. */
    private Long messageId;
}
