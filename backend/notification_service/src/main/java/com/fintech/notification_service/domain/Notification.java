package com.fintech.notification_service.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AccessLevel;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "notification")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "channel", length = 10)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class Notification {

    private static final int MAX_REASON_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "template_id", nullable = false)
    private NotificationTemplate template;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "transaction_id")
    private UUID transactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private NotificationStatus status = NotificationStatus.PENDING;

    @Column(nullable = false, columnDefinition = "text")
    private String message;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "failure_reason", length = MAX_REASON_LENGTH)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    protected Notification(NotificationTemplate template, UUID recipientId,
                           UUID transactionId, Map<String, String> params) {
        this.template = template;
        this.recipientId = recipientId;
        this.transactionId = transactionId;
        this.type = template.getType();
        this.message = template.render(params);
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public void markAsSent() {
        this.status = NotificationStatus.SENT;
        this.sentAt = Instant.now();
        this.failureReason = null;
    }
    public abstract void send(NotificationSender sender);

    public void markAsFailed(String reason) {
        this.status = NotificationStatus.FAILED;
        this.retryCount++;
        if (reason != null && reason.length() > MAX_REASON_LENGTH) {
            reason = reason.substring(0, MAX_REASON_LENGTH);
        }
        this.failureReason = reason;
    }

    public boolean canRetry(int maxRetries) {
        return status == NotificationStatus.FAILED && retryCount < maxRetries;
    }
}