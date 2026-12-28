CREATE TABLE financial_accounts (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    name VARCHAR(120) NOT NULL,
    account_type VARCHAR(32) NOT NULL CHECK (account_type ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'EUR'),
    opening_balance NUMERIC NOT NULL CHECK (
        opening_balance > '-Infinity'::numeric AND opening_balance < 'Infinity'::numeric
    ),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (id, owner_id, currency)
);

CREATE INDEX financial_accounts_owner_created_idx ON financial_accounts(owner_id, created_at, id);

CREATE TABLE financial_categories (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    name VARCHAR(100) NOT NULL,
    category_type VARCHAR(8) NOT NULL CHECK (category_type IN ('INCOME', 'EXPENSE')),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (owner_id, name, category_type),
    UNIQUE (id, owner_id, category_type)
);

CREATE TABLE financial_transactions (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    account_id UUID NOT NULL,
    transaction_type VARCHAR(8) NOT NULL CHECK (transaction_type IN ('INCOME', 'EXPENSE', 'REVERSAL')),
    amount NUMERIC NOT NULL CHECK (amount > 0 AND amount < 'Infinity'::numeric),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'EUR'),
    occurred_on DATE NOT NULL,
    description VARCHAR(500) NOT NULL CHECK (length(trim(description)) > 0),
    category_id UUID,
    reversal_of_id UUID,
    correction_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    CHECK (
        (transaction_type = 'REVERSAL' AND reversal_of_id IS NOT NULL AND correction_reason IS NOT NULL AND length(trim(correction_reason)) > 0)
        OR (transaction_type IN ('INCOME', 'EXPENSE') AND reversal_of_id IS NULL AND correction_reason IS NULL)
    ),
    FOREIGN KEY (account_id, owner_id, currency)
        REFERENCES financial_accounts(id, owner_id, currency),
    FOREIGN KEY (category_id, owner_id, transaction_type)
        REFERENCES financial_categories(id, owner_id, category_type),
    UNIQUE (reversal_of_id),
    UNIQUE (id, owner_id, account_id, currency),
    FOREIGN KEY (reversal_of_id, owner_id, account_id, currency)
        REFERENCES financial_transactions(id, owner_id, account_id, currency)
);

CREATE INDEX financial_transactions_owner_account_date_idx
    ON financial_transactions(owner_id, account_id, occurred_on DESC, created_at DESC, id DESC);
CREATE INDEX financial_transactions_owner_category_idx
    ON financial_transactions(owner_id, category_id);

CREATE FUNCTION reject_posted_transaction_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Posted financial transactions are immutable';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER financial_transactions_immutable
    BEFORE UPDATE OR DELETE ON financial_transactions
    FOR EACH ROW EXECUTE FUNCTION reject_posted_transaction_mutation();

CREATE TABLE idempotency_records (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    operation_scope VARCHAR(80) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    response_type VARCHAR(40),
    response_id UUID,
    created_at TIMESTAMPTZ NOT NULL,
    CHECK ((response_type IS NULL) = (response_id IS NULL)),
    UNIQUE (owner_id, operation_scope, idempotency_key)
);

CREATE TABLE audit_events (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    action VARCHAR(80) NOT NULL,
    resource_type VARCHAR(40) NOT NULL,
    resource_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX audit_events_owner_time_idx ON audit_events(owner_id, occurred_at DESC);
