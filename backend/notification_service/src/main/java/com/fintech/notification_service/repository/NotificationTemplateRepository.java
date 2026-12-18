package com.fintech.notification_service.repository;

import com.fintech.notification_service.domain.NotificationTemplate;
import com.fintech.notification_service.domain.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface NotificationTemplateRepository
        extends JpaRepository<NotificationTemplate, UUID> {

    // Le template actif d'un type (un seul grâce à l'index unique partiel)
    Optional<NotificationTemplate> findByTypeAndActiveTrue(NotificationType type);
}