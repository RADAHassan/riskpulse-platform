-- Interdit toute modification ou suppression : le journal est en ajout seul
CREATE OR REPLACE FUNCTION forbid_audit_modification()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'Le journal d''audit est en ajout seul : % interdit sur %',
        TG_OP, TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_log_immutable
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION forbid_audit_modification();

CREATE TRIGGER trg_audit_change_immutable
    BEFORE UPDATE OR DELETE ON audit_change
    FOR EACH ROW EXECUTE FUNCTION forbid_audit_modification();

-- TRUNCATE ne déclenche pas les triggers de ligne : il faut un trigger dédié
CREATE TRIGGER trg_audit_log_no_truncate
    BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_audit_modification();

CREATE TRIGGER trg_audit_change_no_truncate
    BEFORE TRUNCATE ON audit_change
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_audit_modification();