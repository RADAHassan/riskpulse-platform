-- ============================================================
-- risk-service : schéma initial
-- Alignement sur le contrat v1.0 (sections 4.2 et 4.4)
-- ============================================================

-- Politique de décision (seuils) ------------------------------
CREATE TABLE risk_policies (
                               id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                               approve_threshold     NUMERIC(5,4) NOT NULL,
                               block_threshold       NUMERIC(5,4) NOT NULL,
                               uncertainty_threshold NUMERIC(5,4) NOT NULL,
                               active                BOOLEAN      NOT NULL DEFAULT FALSE,
                               created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
                               CONSTRAINT ck_policy_range CHECK (
                                   approve_threshold     BETWEEN 0 AND 1 AND
                                   block_threshold       BETWEEN 0 AND 1 AND
                                   uncertainty_threshold BETWEEN 0 AND 1
                                   ),
                               CONSTRAINT ck_policy_order CHECK (approve_threshold < block_threshold)
);

-- Une seule politique active à la fois
CREATE UNIQUE INDEX ux_risk_policies_single_active
    ON risk_policies (active) WHERE active = TRUE;

-- Évaluations du risque ---------------------------------------
CREATE TABLE risk_assessments (
                                  id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                  transaction_id    UUID         NOT NULL,
                                  customer_id       UUID         NOT NULL,
                                  policy_id         UUID         REFERENCES risk_policies (id),
                                  decision          VARCHAR(10)  NOT NULL,
                                  reason            VARCHAR(30)  NOT NULL,
                                  fraud_probability NUMERIC(6,5),
                                  uncertainty       NUMERIC(6,5),
                                  model_version     VARCHAR(100),
                                  inference_time_ms INTEGER,
                                  correlation_id    VARCHAR(64),
                                  assessed_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

                                  CONSTRAINT ck_assessment_decision
                                      CHECK (decision IN ('APPROVE', 'BLOCK', 'REVIEW')),
                                  CONSTRAINT ck_assessment_reason
                                      CHECK (reason IN ('LOW_RISK', 'HIGH_RISK', 'HIGH_UNCERTAINTY',
                                                        'GRAY_ZONE', 'ML_UNAVAILABLE')),
                                  CONSTRAINT ck_assessment_probability
                                      CHECK (fraud_probability IS NULL OR fraud_probability BETWEEN 0 AND 1),
                                  CONSTRAINT ck_assessment_uncertainty
                                      CHECK (uncertainty IS NULL OR uncertainty BETWEEN 0 AND 1),
    -- Si le modèle a répondu, probabilité, incertitude et version sont obligatoires
                                  CONSTRAINT ck_assessment_ml_fields CHECK (
                                      reason = 'ML_UNAVAILABLE'
                                          OR (fraud_probability IS NOT NULL
                                          AND uncertainty IS NOT NULL
                                          AND model_version IS NOT NULL)
                                      ),
    -- Repli : toujours REVIEW, jamais un blocage aveugle
                                  CONSTRAINT ck_assessment_fallback_is_review CHECK (
                                      reason <> 'ML_UNAVAILABLE' OR decision = 'REVIEW'
                                      )
);

-- Idempotence : une seule évaluation par transaction (rejeu possible)
CREATE UNIQUE INDEX ux_risk_assessments_transaction
    ON risk_assessments (transaction_id);
CREATE INDEX ix_risk_assessments_customer ON risk_assessments (customer_id);
CREATE INDEX ix_risk_assessments_decision ON risk_assessments (decision, reason);
CREATE INDEX ix_risk_assessments_assessed_at ON risk_assessments (assessed_at);

-- Revues humaines ---------------------------------------------
CREATE TABLE human_reviews (
                               id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                               assessment_id  UUID         NOT NULL REFERENCES risk_assessments (id),
                               transaction_id UUID         NOT NULL,
                               status         VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
                               final_decision VARCHAR(10),
                               comment        VARCHAR(500),
                               analyst_id     UUID,
                               created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
                               reviewed_at    TIMESTAMPTZ,

                               CONSTRAINT ck_review_status
                                   CHECK (status IN ('PENDING', 'DONE')),
                               CONSTRAINT ck_review_final_decision
                                   CHECK (final_decision IS NULL OR final_decision IN ('APPROVE', 'BLOCK')),
    -- DONE exige un verdict complet, PENDING n'en a aucun
                               CONSTRAINT ck_review_consistency CHECK (
                                   (status = 'PENDING'
                                       AND final_decision IS NULL AND analyst_id IS NULL
                                       AND comment IS NULL AND reviewed_at IS NULL)
                                       OR
                                   (status = 'DONE'
                                       AND final_decision IS NOT NULL AND analyst_id IS NOT NULL
                                       AND comment IS NOT NULL AND reviewed_at IS NOT NULL)
                                   )
);

-- Une seule revue par évaluation et par transaction
CREATE UNIQUE INDEX ux_human_reviews_assessment  ON human_reviews (assessment_id);
CREATE UNIQUE INDEX ux_human_reviews_transaction ON human_reviews (transaction_id);

-- File des cas à revoir (R-01 : statut + plus anciens d'abord)
CREATE INDEX ix_human_reviews_queue ON human_reviews (status, created_at);
-- Jauge fintech_risk_reviews_pending
CREATE INDEX ix_human_reviews_pending ON human_reviews (created_at)
    WHERE status = 'PENDING';