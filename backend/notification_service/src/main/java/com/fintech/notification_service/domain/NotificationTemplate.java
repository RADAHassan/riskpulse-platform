package com.fintech.notification_service.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "notification_template")
@Getter
@Setter
@NoArgsConstructor
public class NotificationTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column(name = "subject_template")
    private String subjectTemplate;

    @Column(name = "body_template", nullable = false, columnDefinition = "text")
    private String bodyTemplate;

    @Column(nullable = false)
    private boolean active = true;

    /** Remplace les {{cle}} du corps par les valeurs de params. */
    public String render(Map<String, String> params) {
        return replace(bodyTemplate, params);
    }

    /** Même principe pour le sujet (utile pour les emails). */
    public String renderSubject(Map<String, String> params) {
        return subjectTemplate == null ? null : replace(subjectTemplate, params);
    }

    private static String replace(String template, Map<String, String> params) {
        String result = template;
        if (params != null) {
            for (Map.Entry<String, String> e : params.entrySet()) {
                result = result.replace("{{" + e.getKey() + "}}",
                        e.getValue() == null ? "" : e.getValue());
            }
        }
        return result;
    }
}