package com.fintech.notification_service.dto;

import com.fintech.notification_service.domain.*;

import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID recipientId,
        UUID transactionId,
        NotificationType type,
        NotificationChannel channel,
        NotificationStatus status,
        String message,
        int retryCount,
        String failureReason,
        Instant createdAt,
        Instant sentAt
) {
    public static NotificationResponse from(Notification n) {
        NotificationChannel channel = (n instanceof EmailNotification)
                ? NotificationChannel.EMAIL : NotificationChannel.SMS;
        return new NotificationResponse(n.getId(), n.getRecipientId(), n.getTransactionId(),
                n.getType(), channel, n.getStatus(), n.getMessage(), n.getRetryCount(),
                n.getFailureReason(), n.getCreatedAt(), n.getSentAt());
    }
}