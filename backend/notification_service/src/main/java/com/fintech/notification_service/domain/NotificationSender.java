package com.fintech.notification_service.domain;

public interface NotificationSender {
    void sendEmail(EmailNotification notification);
    void sendSms(SmsNotification notification);
}