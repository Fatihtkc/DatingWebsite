package com.datingapp.backend.service.impl;

import com.datingapp.backend.monitoring.AppMetrics;
import com.datingapp.backend.model.Token;
import com.datingapp.backend.service.EmailService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.scheduling.annotation.Async;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    /** Asynchronous (Phase 10): the request does not wait for SMTP, and a failure is logged (no address), not answered. */
    @Override
    @Async
    public void sendTokenEmail(String to, String token, Token.TokenType type){

        // S9: the token goes in the fragment (#token=...), which browsers never send to any server, so it reaches
        // no access log, proxy or Referer header. The reset page reads it from there (and still accepts ?token=).
        String resetLink = UriComponentsBuilder.fromUriString(frontendUrl).path("/reset-password").fragment("token=" + token).build().encode().toUriString();
        String body = "Click on this link to complete the process:\n\n" + resetLink;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setSubject("Password Reset");
        message.setText(body);
        message.setFrom("soulm.dating@gmail.com");

        try{
            mailSender.send(message);
            AppMetrics.mail("sent");
        } catch (MailException e){
            AppMetrics.mail("failed");
            log.warn("Password reset e-mail could not be sent: {}", e.getClass().getSimpleName());
        }
    }

    public void sendOtpEmail(String toEmail, String otp){
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(toEmail);
        message.setSubject("Your OTP Code");
        message.setText("Your verification code is: " + otp + "\nThis code will expire in 10 minutes.");
        try{
            mailSender.send(message);
            AppMetrics.mail("sent");
        } catch (MailException e){
            AppMetrics.mail("failed");
            throw e;
        }
    }
}
