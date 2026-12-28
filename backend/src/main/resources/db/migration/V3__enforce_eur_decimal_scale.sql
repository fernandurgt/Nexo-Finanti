ALTER TABLE financial_accounts
    ADD CONSTRAINT financial_accounts_opening_balance_scale_check
    CHECK (opening_balance = trunc(opening_balance, 2));

ALTER TABLE financial_transactions
    ADD CONSTRAINT financial_transactions_amount_scale_check
    CHECK (amount = trunc(amount, 2));
