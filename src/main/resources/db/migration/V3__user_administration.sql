-- Administrator onboarding (invitations) and account administration (role changes, deactivation) with an
-- append-only audit trail.

CREATE TABLE admin_invitations
(
    id               UUID         PRIMARY KEY,
    email            VARCHAR(254) NOT NULL,
    token_hash       VARCHAR(64)  NOT NULL,
    invited_by       UUID         NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    created_at       TIMESTAMPTZ  NOT NULL,
    expires_at       TIMESTAMPTZ  NOT NULL,
    accepted_at      TIMESTAMPTZ,
    accepted_user_id UUID REFERENCES users (id) ON DELETE RESTRICT,
    revoked_at       TIMESTAMPTZ,
    revoked_by       UUID REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT uk_admin_invitations_token UNIQUE (token_hash),
    CONSTRAINT ck_admin_invitations_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_admin_invitations_single_outcome CHECK (accepted_at IS NULL OR revoked_at IS NULL),
    CONSTRAINT ck_admin_invitations_accepted_user CHECK ((accepted_at IS NULL) = (accepted_user_id IS NULL))
);

-- At most one open (neither accepted nor revoked) invitation per e-mail address.
CREATE UNIQUE INDEX uk_admin_invitations_open_email ON admin_invitations (email)
    WHERE accepted_at IS NULL AND revoked_at IS NULL;
CREATE INDEX idx_admin_invitations_created ON admin_invitations (created_at DESC);

CREATE TABLE user_account_history
(
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    action     VARCHAR(30) NOT NULL,
    from_value VARCHAR(20),
    to_value   VARCHAR(20),
    changed_by UUID        NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    comment    VARCHAR(1000),
    changed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_uah_action CHECK (action IN ('ROLE_CHANGED', 'DEACTIVATED', 'REACTIVATED', 'CREATED_BY_INVITATION'))
);

CREATE INDEX idx_uah_user_changed ON user_account_history (user_id, changed_at);

CREATE TRIGGER trg_uah_append_only
    BEFORE UPDATE OR DELETE
    ON user_account_history
    FOR EACH ROW
EXECUTE FUNCTION reject_history_modification();
