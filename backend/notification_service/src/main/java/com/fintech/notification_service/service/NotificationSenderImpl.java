package com.fintech.notification_service.service;

import com.fintech.notification_service.domain.EmailNotification;
import com.fintech.notification_service.domain.NotificationSender;
import com.fintech.notification_service.domain.SmsNotification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationSenderImpl implements NotificationSender {

    private final JavaMailSender mailSender;

    @Value("${notification.mail.from:no-reply@fintech.local}")
    private String from;

    @Override
    public void sendEmail(EmailNotification n) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(n.getRecipientEmail());
        mail.setSubject(n.getSubject());
        mail.setText(n.getMessage());
        mailSender.send(mail);
    }

    @Override
    public void sendSms(SmsNotification n) {
        // SMS simulé : simple journalisation, numéro masqué
        log.info("[SMS simulé] to={} message={}", mask(n.getPhoneNumber()), n.getMessage());
    }

    private String mask(String phone) {
        if (phone == null || phone.length() < 4) return "****";
        return "****" + phone.substring(phone.length() - 4);
    }
}