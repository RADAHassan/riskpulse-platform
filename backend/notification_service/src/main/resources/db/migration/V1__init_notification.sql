-- =====================================================
-- notification_db : templates + journal des notifications
-- Héritage Notification -> Email/Sms en SINGLE_TABLE
-- (colonne discriminante : channel)
-- =====================================================

CREATE TABLE notification_template (
                                       id               UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
                                       type             VARCHAR(40)  NOT NULL,
                                       subject_template VARCHAR(255),
                                       body_template    TEXT         NOT NULL,
                                       active           BOOLEAN      NOT NULL DEFAULT TRUE,
                                       CONSTRAINT ck_template_type CHECK (type IN (
                                                                                   'TRANSACTION_APPROVED', 'TRANSACTION_BLOCKED',
                                                                                   'REVIEW_REQUIRED', 'REVIEW_COMPLETED'))
);

-- un seul template actif par type
CREATE UNIQUE INDEX ux_template_active_type
    ON notification_template (type) WHERE active = TRUE;

CREATE TABLE notification (
                              id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
                              template_id     UUID         NOT NULL
                                  REFERENCES notification_template (id),
                              channel         VARCHAR(10)  NOT NULL,          -- EMAIL | SMS (discriminant)
                              recipient_id    UUID         NOT NULL,
                              transaction_id  UUID,
                              type            VARCHAR(40)  NOT NULL,
                              status          VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
                              message         TEXT         NOT NULL,
                              retry_count     INTEGER      NOT NULL DEFAULT 0,
                              failure_reason  VARCHAR(500),
                              created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
                              sent_at         TIMESTAMPTZ,

    -- champs spécifiques EmailNotification
                              recipient_email VARCHAR(255),
                              subject         VARCHAR(255),
    -- champ spécifique SmsNotification
                              phone_number    VARCHAR(20),

                              CONSTRAINT ck_notif_channel CHECK (channel IN ('EMAIL', 'SMS')),
                              CONSTRAINT ck_notif_status  CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
                              CONSTRAINT ck_notif_type    CHECK (type IN (
                                                                          'TRANSACTION_APPROVED', 'TRANSACTION_BLOCKED',
                                                                          'REVIEW_REQUIRED', 'REVIEW_COMPLETED')),
                              CONSTRAINT ck_notif_retry   CHECK (retry_count >= 0),
                              CONSTRAINT ck_notif_email   CHECK (channel <> 'EMAIL' OR recipient_email IS NOT NULL),
                              CONSTRAINT ck_notif_sms     CHECK (channel <> 'SMS'   OR phone_number IS NOT NULL)
);

CREATE INDEX ix_notif_recipient   ON notification (recipient_id);
CREATE INDEX ix_notif_transaction ON notification (transaction_id);
CREATE INDEX ix_notif_status_date ON notification (status, created_at);

-- Templates par défaut (placeholders {{...}} remplacés par render(params))
INSERT INTO notification_template (type, subject_template, body_template) VALUES
                                                                              ('TRANSACTION_APPROVED', 'Transaction approuvée',
                                                                               'Votre transaction {{transactionId}} de {{amount}} {{currency}} a été approuvée.'),
                                                                              ('TRANSACTION_BLOCKED',  'Transaction bloquée',
                                                                               'Votre transaction {{transactionId}} de {{amount}} {{currency}} a été bloquée.'),
                                                                              ('REVIEW_REQUIRED',      'Transaction en cours de revue',
                                                                               'Votre transaction {{transactionId}} est en cours de vérification par un analyste.'),
                                                                              ('REVIEW_COMPLETED',     'Revue terminée',
                                                                               'La revue de votre transaction {{transactionId}} est terminée : {{verdict}}.');