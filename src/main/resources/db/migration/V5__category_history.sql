-- Append-only audit of category administration (creation, renames, deactivation, reactivation).
-- Categories seeded by V2 predate this table and have no CREATED entry.
CREATE TABLE category_history
(
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id BIGINT       NOT NULL REFERENCES categories (id) ON DELETE RESTRICT,
    action      VARCHAR(20)  NOT NULL,
    from_value  VARCHAR(100),
    to_value    VARCHAR(100),
    changed_by  UUID         NOT NULL REFERENCES users (id) ON DELETE RESTRICT,
    comment     VARCHAR(1000),
    changed_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_ch_action CHECK (action IN ('CREATED', 'RENAMED', 'DEACTIVATED', 'REACTIVATED'))
);

CREATE INDEX idx_ch_category_changed ON category_history (category_id, changed_at);

CREATE TRIGGER trg_ch_append_only
    BEFORE UPDATE OR DELETE
    ON category_history
    FOR EACH ROW
EXECUTE FUNCTION reject_history_modification();
