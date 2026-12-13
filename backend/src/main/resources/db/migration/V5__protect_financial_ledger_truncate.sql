CREATE FUNCTION reject_financial_ledger_truncate() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'TRUNCATE is not permitted on protected financial table %', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER financial_transactions_reject_truncate
    BEFORE TRUNCATE ON financial_transactions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_ledger_truncate();

CREATE TRIGGER financial_transfers_reject_truncate
    BEFORE TRUNCATE ON financial_transfers
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_ledger_truncate();
