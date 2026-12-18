package com.fintech.notification_service.repository;

import com.fintech.notification_service.domain.Notification;
import com.fintech.notification_service.domain.NotificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    // Journal d'un destinataire (paginé)
    Page<Notification> findByRecipientId(UUID recipientId, Pageable pageable);

    // Toutes les notifications liées à une transaction
    List<Notification> findByTransactionId(UUID transactionId);

    // Journal filtré par statut (paginé)
    Page<Notification> findByStatus(NotificationStatus status, Pageable pageable);

    // Notifications échouées à relancer (retryCount sous la limite)
    List<Notification> findByStatusAndRetryCountLessThan(NotificationStatus status,
                                                         int maxRetries);
}