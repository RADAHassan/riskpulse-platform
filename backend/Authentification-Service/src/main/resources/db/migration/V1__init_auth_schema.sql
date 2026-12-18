-- ============================================================
-- auth-service : schéma initial (users + jwt_tokens)
-- ============================================================

CREATE TABLE users (
                       id                    UUID         PRIMARY KEY,
                       email                 VARCHAR(255) NOT NULL,
                       password_hash         VARCHAR(100) NOT NULL,
                       role                  VARCHAR(20)  NOT NULL,
                       enabled               BOOLEAN      NOT NULL DEFAULT TRUE,
                       must_change_password  BOOLEAN      NOT NULL DEFAULT FALSE,
                       created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
                       updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
                       last_login_at         TIMESTAMPTZ,
                       CONSTRAINT chk_users_role CHECK (role IN ('CLIENT', 'ANALYST', 'ADMIN'))
);

-- Email unique sans tenir compte de la casse
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE INDEX ix_users_role ON users (role);

CREATE TABLE jwt_tokens (
                            id          UUID         PRIMARY KEY,
                            token       VARCHAR(64)  NOT NULL,
                            user_id     UUID         NOT NULL,
                            role        VARCHAR(20)  NOT NULL,
                            issued_at   TIMESTAMPTZ  NOT NULL,
                            expires_at  TIMESTAMPTZ  NOT NULL,
                            revoked     BOOLEAN      NOT NULL DEFAULT FALSE,
                            CONSTRAINT uq_jwt_tokens_token UNIQUE (token),
                            CONSTRAINT fk_jwt_tokens_user FOREIGN KEY (user_id) REFERENCES users (id),
                            CONSTRAINT chk_jwt_tokens_role CHECK (role IN ('CLIENT', 'ANALYST', 'ADMIN'))
);

CREATE INDEX ix_jwt_tokens_user ON jwt_tokens (user_id);
CREATE INDEX ix_jwt_tokens_expires ON jwt_tokens (expires_at);