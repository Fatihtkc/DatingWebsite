package com.datingapp.backend.dto.message;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SendMessageDTO {

    @NotNull
    private Long conversationId;

    @NotBlank
    @Size(max = 2000)
    private String content;

    /** Must be false: photos are sent with POST /api/conversations/{id}/images (F8), never as typed content. */
    @NotNull
    private Boolean isImage;

    /** Optional (F8), chosen by the client and echoed in the broadcast and in a send error. */
    @Size(max = 64)
    @Pattern(regexp = "^[A-Za-z0-9_-]*$")
    private String clientMessageId;

}