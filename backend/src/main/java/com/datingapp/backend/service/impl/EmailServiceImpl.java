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

import static com.datingapp.backend.service.Translations.translate;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    /** The sender: the SMTP account unless MAIL_FROM names another address. */
    @Value("${app.mail.from}")
    private String from;

    /** Asynchronous (Phase 10): the request does not wait for SMTP, and a failure is logged (no address), not answered. */
    @Override
    @Async
    public void sendTokenEmail(String to, String token, Token.TokenType type, String language){

        // S9: the token goes in the fragment (#token=...), which browsers never send to any server, so it reaches
        // no access log, proxy or Referer header. The reset page reads it from there (and still accepts ?token=).
        String resetLink = UriComponentsBuilder.fromUriString(frontendUrl).path("/reset-password").fragment("token=" + token).build().encode().toUriString();
        String body = translate(language, "Open this link to choose a new password. It works once and for 15 minutes:") + "\n\n" + resetLink;

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setSubject(translate(language, "Reset your SoulM password"));
        message.setText(body);
        message.setFrom(from);

        try{
            mailSender.send(message);
            AppMetrics.mail("sent");
        } catch (MailException e){
            AppMetrics.mail("failed");
            log.warn("Password reset e-mail could not be sent: {}", e.getClass().getSimpleName());
        }
    }

    @Override
    public void sendOtpEmail(String toEmail, String otp, String language){
        send(toEmail, translate(language, "Your SoulM verification code"), translate(language, "Your verification code is:") + " " + otp
            + "\n" + translate(language, "It works for 10 minutes."));
    }

    @Override
    public void sendLoginCodeEmail(String toEmail, String code, String language){
        send(toEmail, translate(language, "Your SoulM login code"), translate(language, "Your login code is:") + " " + code
            + "\n" + translate(language, "It works for 10 minutes.") + "\n\n"
            + translate(language, "We ask for it because there were many failed logins for your account. If you are not logging in right now, somebody knows your password: reset it on the login page."));
    }

    @Override
    public void sendAppealDecisionEmail(String toEmail, boolean accepted, String language){
        send(toEmail, translate(language, "Your SoulM appeal"), accepted
            ? translate(language, "We looked at your account again and lifted the suspension. You can log in as before:") + " " + frontendUrl + "/login"
            : translate(language, "We looked at your account again and decided to keep the suspension. This decision is final."));
    }

    private void send(String to, String subject, String text){
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        message.setFrom(from);
        try{
            mailSender.send(message);
            AppMetrics.mail("sent");
        } catch (MailException e){
            AppMetrics.mail("failed");
            throw e;
        }
    }
}
