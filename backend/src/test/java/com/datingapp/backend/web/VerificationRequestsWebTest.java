package com.datingapp.backend.web;

import com.datingapp.backend.controller.VerificationController;
import com.datingapp.backend.model.Token;
import com.datingapp.backend.service.VerificationService;
import com.datingapp.backend.service.impl.EmailServiceImpl;
import com.datingapp.backend.support.SecuredWebMvcTest;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S9: the e-mail, the one-time code and the reset token travel in JSON bodies, never in the URL (access logs,
 * proxies, browser history), and the reset link carries the token in the fragment.
 */
@WebMvcTest(VerificationController.class)
@SecuredWebMvcTest
class VerificationRequestsWebTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private VerificationService verificationService;

    @Test
    void codesAreRequestedAndCheckedWithABody() throws Exception {
        mockMvc.perform(post("/api/auth/send-verification").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"ann@example.test\"}"))
            .andExpect(status().isOk());
        verify(verificationService).sendVerificationCode("ann@example.test");

        mockMvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"ann@example.test\",\"otp\":\"123456\"}"))
            .andExpect(status().isOk());
        verify(verificationService).verifyOtp("ann@example.test", "123456");
    }

    @Test
    void theOldQueryStringFormIsRefusedAndNeverReachesTheService() throws Exception {
        mockMvc.perform(post("/api/auth/send-verification").param("email", "ann@example.test")).andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/auth/verify").param("email", "ann@example.test").param("otp", "123456")).andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/auth/validate").param("token", "t").param("type", "PASSWORD_RESET")).andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(verificationService);
    }

    @Test
    void aCodeMustBeSixDigitsAndTheAddressAnAddress() throws Exception {
        mockMvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"ann@example.test\",\"otp\":\"12a456\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.otp").exists());
        mockMvc.perform(post("/api/auth/send-verification").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"not-an-address\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.fieldErrors.email").exists());

        verifyNoInteractions(verificationService);
    }

    @Test
    void aResetTokenIsValidatedWithABody() throws Exception {
        mockMvc.perform(post("/api/auth/validate").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"abc\",\"type\":\"PASSWORD_RESET\"}"))
            .andExpect(status().isOk());
        verify(verificationService).validateToken("abc", "PASSWORD_RESET");
    }

    @Test
    void theResetLinkCarriesTheTokenInTheFragment(){
        JavaMailSender sender = mock(JavaMailSender.class);
        EmailServiceImpl email = new EmailServiceImpl(sender);
        ReflectionTestUtils.setField(email, "frontendUrl", "https://soulm.example");

        email.sendTokenEmail("ann@example.test", "4f1c-token", Token.TokenType.PASSWORD_RESET, "en");

        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(sent.capture());
        assertThat(sent.getValue().getText()).contains("https://soulm.example/reset-password#token=4f1c-token").doesNotContain("?token=");
    }
}
