package com.fintech.notification_service.service;

import com.fintech.notification_service.domain.*;
import com.fintech.notification_service.dto.NotificationResponse;
import com.fintech.notification_service.dto.SendNotificationRequest;
import com.fintech.notification_service.exception.TemplateNotFoundException;
import com.fintech.notification_service.repository.NotificationRepository;
import com.fintech.notification_service.repository.NotificationTemplateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationTemplateRepository templateRepository;
    private final NotificationSender sender;

    @Value("${notification.max-retries:3}")
    private int maxRetries;

    /** I-05 : crée la notification, tente l'envoi, journalise le résultat. */
    @Transactional
    public NotificationResponse send(SendNotificationRequest req) {
        NotificationTemplate template = templateRepository
                .findByTypeAndActiveTrue(req.type())
                .orElseThrow(() -> new TemplateNotFoundException(
                        "Aucun template actif pour le type " + req.type()));

        Map<String, String> params = req.params() == null ? Map.of() : req.params();

        Notification notification = switch (req.channel()) {
            case EMAIL -> {
                if (req.recipientEmail() == null || req.recipientEmail().isBlank()) {
                    throw new IllegalArgumentException("recipientEmail est requis pour le canal EMAIL");
                }
                yield new EmailNotification(template, req.recipientId(),
                        req.transactionId(), req.recipientEmail(), params);
            }
            case SMS -> {
                if (req.phoneNumber() == null || req.phoneNumber().isBlank()) {
                    throw new IllegalArgumentException("phoneNumber est requis pour le canal SMS");
                }
                yield new SmsNotification(template, req.recipientId(),
                        req.transactionId(), req.phoneNumber(), params);
            }
        };

        attemptSend(notification);
        return NotificationResponse.from(notificationRepository.save(notification));
    }

    /** Relance les notifications FAILED qui n'ont pas atteint la limite d'essais. */
    @Transactional
    public int retryFailed() {
        var failed = notificationRepository
                .findByStatusAndRetryCountLessThan(NotificationStatus.FAILED, maxRetries);
        failed.stream()
                .filter(n -> n.canRetry(maxRetries))
                .forEach(this::attemptSend);
        notificationRepository.saveAll(failed);
        return failed.size();
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> findByRecipient(UUID recipientId, Pageable pageable) {
        return notificationRepository.findByRecipientId(recipientId, pageable)
                .map(NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> findByStatus(NotificationStatus status, Pageable pageable) {
        return notificationRepository.findByStatus(status, pageable)
                .map(NotificationResponse::from);
    }

    private void attemptSend(Notification notification) {
        try {
            notification.send(sender);
            notification.markAsSent();
        } catch (Exception e) {
            log.warn("Échec d'envoi de la notification {} : {}", notification.getId(), e.getMessage());
            notification.markAsFailed(e.getMessage());
        }
    }
}