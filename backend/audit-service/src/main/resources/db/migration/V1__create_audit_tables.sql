-- Journal d'audit : une ligne par événement important de la plateforme
CREATE TABLE audit_log (
                           id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
                           event_type      VARCHAR(100) NOT NULL,   -- ex. TRANSACTION_APPROVED (filtre AU-01)
                           source_service  VARCHAR(50)  NOT NULL,   -- auth, customer, transaction, risk...
                           entity_type     VARCHAR(50)  NOT NULL,   -- TRANSACTION, ACCOUNT, REVIEW...
                           entity_id       VARCHAR(64)  NOT NULL,
                           actor_id        UUID,                    -- NULL si l'acteur est SYSTEM
                           actor_role      VARCHAR(20)  NOT NULL,   -- CLIENT, ANALYST, ADMIN, SYSTEM
                           action          VARCHAR(30)  NOT NULL,
                           outcome         VARCHAR(10)  NOT NULL,
                           ip_address      VARCHAR(45),
                           correlation_id  VARCHAR(64)  NOT NULL,
                           payload         JSONB,                   -- sans secret
                           occurred_at     TIMESTAMPTZ  NOT NULL,   -- moment de l'événement (émetteur)
                           recorded_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),  -- moment de l'enregistrement

                           CONSTRAINT chk_audit_action CHECK (action IN
                               ('CREATE', 'UPDATE', 'DELETE', 'STATUS_CHANGE', 'LOGIN', 'RISK_DECISION')),
    CONSTRAINT chk_audit_outcome CHECK (outcome IN ('SUCCESS', 'FAILURE')),
    CONSTRAINT chk_audit_actor_role CHECK (actor_role IN
        ('CLIENT', 'ANALYST', 'ADMIN', 'SYSTEM'))
);

-- Détail des champs modifiés (avant / après) pour un événement
CREATE TABLE audit_change (
                              id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
                              audit_log_id  UUID         NOT NULL REFERENCES audit_log (id),
                              field_name    VARCHAR(100) NOT NULL,
                              old_value     TEXT,
                              new_value     TEXT
);

-- Index alignés sur les filtres de AU-01
CREATE INDEX idx_audit_log_event_type     ON audit_log (event_type);
CREATE INDEX idx_audit_log_entity         ON audit_log (entity_type, entity_id);
CREATE INDEX idx_audit_log_actor          ON audit_log (actor_id);
CREATE INDEX idx_audit_log_occurred_at    ON audit_log (occurred_at DESC);
CREATE INDEX idx_audit_log_correlation_id ON audit_log (correlation_id);
CREATE INDEX idx_audit_change_log_id      ON audit_change (audit_log_id);