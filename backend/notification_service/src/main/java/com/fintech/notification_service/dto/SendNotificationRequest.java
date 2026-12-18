package com.fintech.notification_service.dto;

import com.fintech.notification_service.domain.NotificationChannel;
import com.fintech.notification_service.domain.NotificationType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

public record SendNotificationRequest(
        @NotNull UUID recipientId,
        UUID transactionId,
        @NotNull NotificationType type,
        @NotNull NotificationChannel channel,
        @Email @Size(max = 255) String recipientEmail,
        @Pattern(regexp = "^\\+[1-9]\\d{7,14}$",
                message = "Format international attendu (+212612345678)") String phoneNumber,
        Map<String, String> params
) {}