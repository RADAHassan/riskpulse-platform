-- =====================================================================
-- transaction-service : schéma initial
-- Correspond aux entités Transaction / Transfer / Withdrawal / Deposit
-- (héritage SINGLE_TABLE, discriminant = colonne "type")
-- =====================================================================

CREATE TABLE transactions (
                              id                          UUID            PRIMARY KEY,
                              type                        VARCHAR(20)     NOT NULL,
                              reference                   VARCHAR(40)     NOT NULL,
                              customer_id                 UUID            NOT NULL,
                              account_id                  UUID            NOT NULL,
                              amount                      NUMERIC(19, 2)  NOT NULL,
                              currency                    VARCHAR(3)      NOT NULL,
                              method                      VARCHAR(20)     NOT NULL,
                              description                 VARCHAR(140),
                              status                      VARCHAR(20)     NOT NULL,
                              idempotency_key             UUID            NOT NULL,
                              request_hash                VARCHAR(64)     NOT NULL,
                              failure_reason              VARCHAR(255),

    -- Bénéficiaire (rempli uniquement pour TRANSFER)
                              beneficiary_account_number  VARCHAR(34),
                              beneficiary_name            VARCHAR(100),
                              beneficiary_country         VARCHAR(2),

    -- Résultat de l'évaluation du risque (I-03)
                              risk_assessment_id          UUID,
                              risk_decision               VARCHAR(10),
                              risk_reason                 VARCHAR(30),
                              risk_probability            NUMERIC(5, 4),
                              risk_uncertainty            NUMERIC(5, 4),
                              risk_model_version          VARCHAR(50),
                              risk_review_id              UUID,

                              created_at                  TIMESTAMPTZ     NOT NULL,
                              updated_at                  TIMESTAMPTZ     NOT NULL,
                              version                     BIGINT          NOT NULL DEFAULT 0,

                              CONSTRAINT uk_tx_reference UNIQUE (reference),
                              CONSTRAINT uk_tx_customer_idempotency UNIQUE (customer_id, idempotency_key),

                              CONSTRAINT ck_tx_type CHECK (type IN ('TRANSFER', 'WITHDRAWAL', 'DEPOSIT')),
                              CONSTRAINT ck_tx_method CHECK (method IN
                                                             ('CASH', 'CHEQUE', 'BANK_TRANSFER', 'ATM', 'BRANCH', 'ONLINE', 'MOBILE')),
                              CONSTRAINT ck_tx_status CHECK (status IN
                                                             ('PENDING', 'APPROVED', 'BLOCKED', 'UNDER_REVIEW', 'FAILED')),
                              CONSTRAINT ck_tx_risk_decision CHECK (risk_decision IS NULL
                                  OR risk_decision IN ('APPROVE', 'BLOCK', 'REVIEW')),
                              CONSTRAINT ck_tx_amount_positive CHECK (amount > 0),

    -- Cohérence type / méthode
                              CONSTRAINT ck_tx_type_method CHECK (
                                  (type = 'TRANSFER'   AND method IN ('ONLINE', 'MOBILE')) OR
                                  (type = 'WITHDRAWAL' AND method IN ('ATM', 'BRANCH')) OR
                                  (type = 'DEPOSIT'    AND method IN ('CASH', 'CHEQUE', 'BANK_TRANSFER'))
                                  ),

    -- Un virement a toujours un bénéficiaire
                              CONSTRAINT ck_tx_transfer_beneficiary CHECK (
                                  type <> 'TRANSFER' OR beneficiary_account_number IS NOT NULL
                                  )
);

-- Historique d'un client (T-05, tri par défaut createdAt desc)
CREATE INDEX idx_tx_customer_created ON transactions (customer_id, created_at DESC);

-- Filtre par compte
CREATE INDEX idx_tx_account ON transactions (account_id);

-- Filtre par statut (vue analyste)
CREATE INDEX idx_tx_status ON transactions (status);

-- Filtre par type et par période
CREATE INDEX idx_tx_type_created ON transactions (type, created_at DESC);