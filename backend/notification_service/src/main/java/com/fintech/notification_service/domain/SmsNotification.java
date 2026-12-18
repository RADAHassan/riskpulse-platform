package com.fintech.notification_service.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;
import java.util.UUID;

@Entity
@DiscriminatorValue("SMS")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SmsNotification extends Notification {

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;
    @Override
    public void send(NotificationSender sender) {
        sender.sendSms(this);
    }

    public SmsNotification(NotificationTemplate template, UUID recipientId,
                           UUID transactionId, String phoneNumber,
                           Map<String, String> params) {
        super(template, recipientId, transactionId, params);
        this.phoneNumber = phoneNumber;
    }
}