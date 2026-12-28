ALTER TABLE financial_transactions
    ALTER COLUMN transaction_type TYPE VARCHAR(16);

ALTER TABLE financial_transactions
    DROP CONSTRAINT financial_transactions_transaction_type_check;

ALTER TABLE financial_transactions
    ADD CONSTRAINT financial_transactions_transaction_type_check
    CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'REVERSAL', 'TRANSFER_OUT', 'TRANSFER_IN'));

CREATE TABLE financial_transfers (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    source_account_id UUID NOT NULL,
    destination_account_id UUID NOT NULL,
    amount NUMERIC NOT NULL CHECK (
        amount > 0 AND amount < 'Infinity'::numeric AND amount = trunc(amount, 2)
    ),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'EUR'),
    occurred_on DATE NOT NULL,
    description VARCHAR(500) NOT NULL CHECK (length(trim(description)) > 0),
    created_at TIMESTAMPTZ NOT NULL,
    CHECK (source_account_id <> destination_account_id),
    UNIQUE (id, owner_id),
    FOREIGN KEY (source_account_id, owner_id, currency)
        REFERENCES financial_accounts(id, owner_id, currency),
    FOREIGN KEY (destination_account_id, owner_id, currency)
        REFERENCES financial_accounts(id, owner_id, currency)
);

ALTER TABLE financial_transactions
    ADD COLUMN transfer_id UUID,
    ADD COLUMN transfer_leg VARCHAR(3),
    DROP CONSTRAINT financial_transactions_check;

ALTER TABLE financial_transactions
    ADD CONSTRAINT financial_transactions_transfer_shape_check
    CHECK (
        (transaction_type = 'REVERSAL'
            AND reversal_of_id IS NOT NULL
            AND correction_reason IS NOT NULL
            AND length(trim(correction_reason)) > 0
            AND transfer_id IS NULL
            AND transfer_leg IS NULL)
        OR (transaction_type IN ('INCOME', 'EXPENSE')
            AND reversal_of_id IS NULL
            AND correction_reason IS NULL
            AND transfer_id IS NULL
            AND transfer_leg IS NULL)
        OR (transaction_type = 'TRANSFER_OUT'
            AND reversal_of_id IS NULL
            AND correction_reason IS NULL
            AND category_id IS NULL
            AND transfer_id IS NOT NULL
            AND transfer_leg = 'OUT')
        OR (transaction_type = 'TRANSFER_IN'
            AND reversal_of_id IS NULL
            AND correction_reason IS NULL
            AND category_id IS NULL
            AND transfer_id IS NOT NULL
            AND transfer_leg = 'IN')
    );

ALTER TABLE financial_transactions
    ADD CONSTRAINT financial_transactions_transfer_owner_fk
    FOREIGN KEY (transfer_id, owner_id)
    REFERENCES financial_transfers(id, owner_id);

CREATE UNIQUE INDEX financial_transactions_transfer_leg_unique_idx
    ON financial_transactions(transfer_id, transfer_leg)
    WHERE transfer_id IS NOT NULL;

CREATE FUNCTION reject_financial_transfer_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Posted financial transfers are immutable: % is not permitted', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER financial_transfers_immutable
    BEFORE UPDATE OR DELETE ON financial_transfers
    FOR EACH ROW EXECUTE FUNCTION reject_financial_transfer_mutation();

CREATE FUNCTION reject_transfer_leg_reversal() RETURNS trigger AS $$
BEGIN
    IF NEW.transaction_type = 'REVERSAL'
       AND EXISTS (
           SELECT 1 FROM financial_transactions original
           WHERE original.id = NEW.reversal_of_id AND original.transfer_id IS NOT NULL
       ) THEN
        RAISE EXCEPTION 'A transfer leg cannot be reversed individually';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER financial_transactions_reject_single_transfer_reversal
    BEFORE INSERT ON financial_transactions
    FOR EACH ROW EXECUTE FUNCTION reject_transfer_leg_reversal();

CREATE FUNCTION enforce_complete_financial_transfer() RETURNS trigger AS $$
DECLARE
    target_transfer_id UUID;
    transfer_row financial_transfers%ROWTYPE;
    leg_count INTEGER;
BEGIN
    IF TG_TABLE_NAME = 'financial_transfers' THEN
        target_transfer_id := NEW.id;
    ELSE
        target_transfer_id := NEW.transfer_id;
    END IF;
    IF target_transfer_id IS NULL THEN
        RETURN NULL;
    END IF;

    SELECT * INTO transfer_row FROM financial_transfers WHERE id = target_transfer_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Transfer % does not exist', target_transfer_id;
    END IF;

    SELECT COUNT(*) INTO leg_count
    FROM financial_transactions WHERE transfer_id = target_transfer_id;
    IF leg_count <> 2
       OR NOT EXISTS (
           SELECT 1 FROM financial_transactions t
           WHERE t.transfer_id = target_transfer_id
             AND t.transfer_leg = 'OUT'
             AND t.transaction_type = 'TRANSFER_OUT'
             AND t.owner_id = transfer_row.owner_id
             AND t.account_id = transfer_row.source_account_id
             AND t.amount = transfer_row.amount
             AND t.currency = transfer_row.currency
             AND t.occurred_on = transfer_row.occurred_on
             AND t.description = transfer_row.description
       )
       OR NOT EXISTS (
           SELECT 1 FROM financial_transactions t
           WHERE t.transfer_id = target_transfer_id
             AND t.transfer_leg = 'IN'
             AND t.transaction_type = 'TRANSFER_IN'
             AND t.owner_id = transfer_row.owner_id
             AND t.account_id = transfer_row.destination_account_id
             AND t.amount = transfer_row.amount
             AND t.currency = transfer_row.currency
             AND t.occurred_on = transfer_row.occurred_on
             AND t.description = transfer_row.description
       ) THEN
        RAISE EXCEPTION 'Transfer % must commit with matching outbound and inbound legs', target_transfer_id;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER financial_transfers_require_complete_pair
    AFTER INSERT ON financial_transfers
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION enforce_complete_financial_transfer();

CREATE CONSTRAINT TRIGGER financial_transactions_require_complete_transfer_pair
    AFTER INSERT ON financial_transactions
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW WHEN (NEW.transfer_id IS NOT NULL)
    EXECUTE FUNCTION enforce_complete_financial_transfer();
