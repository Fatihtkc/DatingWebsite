package com.datingapp.backend.dto.complaint;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/** V14: a member reports a photo they received in a chat. The reason is optional. */
@Data
@NoArgsConstructor
public class ChatPhotoReportDTO {

    @NotNull
    private Long conversationId;

    @NotNull
    private Long messageId;

    @Size(max = 1000)
    private String reason;
}
