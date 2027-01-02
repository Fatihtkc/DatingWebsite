package com.datingapp.backend.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;
import java.util.Map;

public record ErrorResponse(
        LocalDateTime timestamp,
        int status,
        String code,
        String message,
        String path,
        Map<String, String> fieldErrors,
        /** A fixed value behind the message when there is one (ACCOUNT_BANNED: the ban reason), so clients can word it themselves. */
        @JsonInclude(JsonInclude.Include.NON_NULL) String reason){

    public ErrorResponse(LocalDateTime timestamp, int status, String code, String message, String path, Map<String, String> fieldErrors){
        this(timestamp, status, code, message, path, fieldErrors, null);
    }
}
