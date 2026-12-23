package com.datingapp.backend.web;

import com.datingapp.backend.exception.AccountBannedException;
import com.datingapp.backend.exception.InvalidCredentialsException;
import com.datingapp.backend.exception.InvalidRefreshTokenException;
import com.datingapp.backend.support.SecuredWebMvcTest;
import com.datingapp.backend.support.WithMockAccount;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 4 (root issue F1): every exception below used to fall into the catch-all and answer 500. Each now
 * has its own status and code in the standard ErrorResponse envelope. A test-only controller throws them.
 */
@WebMvcTest(GlobalExceptionHandlerWebTest.ThrowingController.class)
@SecuredWebMvcTest
@Import(GlobalExceptionHandlerWebTest.ThrowingController.class)
@ExtendWith(OutputCaptureExtension.class)
@WithMockAccount(id = 3)
class GlobalExceptionHandlerWebTest {

    private static final String SECRET_VALUE = "someone.private@example.test";

    @RestController
    static class ThrowingController {

        @GetMapping("/test/throw/{kind}")
        String doThrow(@PathVariable String kind){
            switch(kind){
                case "invalid-credentials" -> throw new InvalidCredentialsException();
                case "account-banned" -> throw new AccountBannedException();
                case "invalid-refresh" -> throw new InvalidRefreshTokenException();
                case "bad-credentials" -> throw new BadCredentialsException("Refresh token reuse detected");
                case "username-not-found" -> throw new UsernameNotFoundException("Not found: " + SECRET_VALUE);
                case "status-429" -> throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Please wait before requesting another verification code.");
                case "status-404" -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Nothing here.");
                case "status-503" -> throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "internal detail");
                case "upload-too-large" -> throw new MaxUploadSizeExceededException(5_000_000L);
                case "integrity" -> throw new DataIntegrityViolationException(
                    "could not execute statement [Duplicate entry '" + SECRET_VALUE + "' for key 'users.UK6dotkott2kjsp8vw4d0m25fb7']",
                    new SQLIntegrityConstraintViolationException(
                        "Duplicate entry '" + SECRET_VALUE + "' for key 'users.UK6dotkott2kjsp8vw4d0m25fb7'", "23000", 1062));
                case "device-proof" -> throw new com.datingapp.backend.exception.DeviceProofRequiredException();
                case "push-unavailable" -> throw new com.datingapp.backend.exception.PushUnavailableException();
                case "bad-request" -> throw new com.datingapp.backend.exception.BadRequestException("Only JPG and PNG images are supported.");
                case "illegal-argument" -> throw new IllegalArgumentException("internal detail " + SECRET_VALUE);
                default -> throw new IllegalStateException("unknown kind");
            }
        }

        @GetMapping("/test/range")
        String range(@RequestParam("distanceKm") @Min(1) @Max(100) int distanceKm){
            return "ok";
        }

        @PostMapping(path = "/test/json", consumes = MediaType.APPLICATION_JSON_VALUE)
        String json(@RequestBody Map<String, Object> body){
            return "ok";
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void deviceOwnershipAndPushOutagesHaveTheirOwnCodes() throws Exception {
        expect("device-proof", 428, "DEVICE_PROOF_REQUIRED");
        expect("push-unavailable", 503, "PUSH_UNAVAILABLE").andExpect(jsonPath("$.message").value("Notifications are not available right now."));
    }

    @Test
    void aMessageWrittenForTheUserIsKeptAndAnyOtherIllegalArgumentStaysGeneric() throws Exception {
        // F12: same status and code for both; only BadRequestException's own text reaches the client.
        expect("bad-request", 400, "INVALID_REQUEST").andExpect(jsonPath("$.message").value("Only JPG and PNG images are supported."));
        expect("illegal-argument", 400, "INVALID_REQUEST").andExpect(jsonPath("$.message").value("The request is invalid."));
    }

    @Test
    void loginFailuresHaveTheirOwnCodes() throws Exception {
        expect("invalid-credentials", 401, "INVALID_CREDENTIALS").andExpect(jsonPath("$.message").value(InvalidCredentialsException.MESSAGE));
        expect("account-banned", 403, "ACCOUNT_BANNED");
    }

    @Test
    void refreshFailuresAndSpringAuthFailuresAre401WithoutDetail() throws Exception {
        expect("invalid-refresh", 401, "INVALID_REFRESH_TOKEN").andExpect(jsonPath("$.message").value(InvalidRefreshTokenException.MESSAGE));
        // The internal reason ("reuse detected", the e-mail) never reaches the client.
        expect("bad-credentials", 401, "INVALID_CREDENTIALS").andExpect(jsonPath("$.message").value(InvalidCredentialsException.MESSAGE));
        expect("username-not-found", 401, "INVALID_CREDENTIALS").andExpect(jsonPath("$.message").value(InvalidCredentialsException.MESSAGE));
    }

    @Test
    void responseStatusExceptionKeepsItsOwnStatus() throws Exception {
        expect("status-429", 429, "TOO_MANY_REQUESTS").andExpect(jsonPath("$.message").value("Please wait before requesting another verification code."));
        expect("status-404", 404, "NOT_FOUND").andExpect(jsonPath("$.message").value("Nothing here."));
        // 5xx reasons are not shown.
        expect("status-503", 503, "SERVICE_UNAVAILABLE").andExpect(jsonPath("$.message").value("An unexpected error occurred."));
    }

    @Test
    void methodParameterValidationIs400WithTheParameterAsField() throws Exception {
        mockMvc.perform(get("/test/range").param("distanceKm", "0"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.distanceKm").exists());

        mockMvc.perform(get("/test/range").param("distanceKm", "101"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.distanceKm").exists());
    }

    @Test
    void routingAndTransportErrorsAreNot500() throws Exception {
        mockMvc.perform(delete("/test/range"))
            .andExpect(status().isMethodNotAllowed())
            .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));

        mockMvc.perform(get("/test/no/such/path"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mockMvc.perform(post("/test/json").contentType(MediaType.TEXT_PLAIN).content("hello"))
            .andExpect(status().isUnsupportedMediaType())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        expect("upload-too-large", 413, "PAYLOAD_TOO_LARGE");
    }

    @Test
    void integrityViolationIs409WithoutSqlDetailInTheResponseOrTheLog(CapturedOutput output) throws Exception {
        String body = expect("integrity", 409, "CONFLICT")
            .andExpect(jsonPath("$.message").value("The request conflicts with existing data."))
            .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(SECRET_VALUE).doesNotContain("UK6dot").doesNotContain("Duplicate").doesNotContain("users");

        // The log keeps what an operator needs (SQL state, vendor code) but never the quoted values.
        assertThat(output.getAll()).contains("Data integrity violation").contains("23000").contains("1062");
        assertThat(output.getAll()).doesNotContain(SECRET_VALUE);
    }

    private org.springframework.test.web.servlet.ResultActions expect(String kind, int status, String code) throws Exception {
        return mockMvc.perform(get("/test/throw/" + kind))
            .andExpect(status().is(status))
            .andExpect(jsonPath("$.status").value(status))
            .andExpect(jsonPath("$.code").value(code))
            .andExpect(jsonPath("$.path").value("/test/throw/" + kind));
    }
}
