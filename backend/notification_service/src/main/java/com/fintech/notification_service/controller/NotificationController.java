package com.fintech.notification_service.controller;

import com.fintech.notification_service.domain.NotificationStatus;
import com.fintech.notification_service.dto.NotificationResponse;
import com.fintech.notification_service.dto.SendNotificationRequest;
import com.fintech.notification_service.service.NotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/internal/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService service;

    // I-05 : envoyer une notification
    @PostMapping
    public ResponseEntity<NotificationResponse> send(@Valid @RequestBody SendNotificationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.send(request));
    }

    // Journal : par destinataire OU par statut (au moins un des deux)
    @GetMapping
    public PagedModel<NotificationResponse> list(
            @RequestParam(required = false) UUID recipientId,
            @RequestParam(required = false) NotificationStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size doit être compris entre 1 et 100");
        }
        var pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<NotificationResponse> result;
        if (recipientId != null) {
            result = service.findByRecipient(recipientId, pageable);
        } else if (status != null) {
            result = service.findByStatus(status, pageable);
        } else {
            throw new IllegalArgumentException("recipientId ou status est requis");
        }
        return new PagedModel<>(result);
    }

    // Relance des envois échoués
    @PostMapping("/retry")
    public Map<String, Integer> retry() {
        return Map.of("retried", service.retryFailed());
    }
}