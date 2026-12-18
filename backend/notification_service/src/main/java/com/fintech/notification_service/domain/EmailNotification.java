package com.fintech.notification_service.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.UUID;

@Entity
@DiscriminatorValue("EMAIL")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailNotification extends Notification {

    @Column(name = "recipient_email", length = 255)
    private String recipientEmail;

    @Column(length = 255)
    private String subject;
    @Override
    public void send(NotificationSender sender) {
        sender.sendEmail(this);
    }

    public EmailNotification(NotificationTemplate template, UUID recipientId,
                             UUID transactionId, String recipientEmail,
                             Map<String, String> params) {
        super(template, recipientId, transactionId, params);
        this.recipientEmail = recipientEmail;
        this.subject = template.renderSubject(params);
    }
}