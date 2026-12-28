-- Enforce the accepted full-reversal policy at the database boundary.
-- V1 already provides UNIQUE(reversal_of_id), which prevents concurrent duplicate reversals.
CREATE FUNCTION public.enforce_full_transaction_reversal() RETURNS trigger AS $$
DECLARE
    original_transaction public.financial_transactions%ROWTYPE;
BEGIN
    IF NEW.transaction_type <> 'REVERSAL' THEN
        RETURN NEW;
    END IF;

    SELECT *
    INTO original_transaction
    FROM public.financial_transactions
    WHERE id = NEW.reversal_of_id
      AND owner_id = NEW.owner_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'A reversal must reference an existing transaction owned by the same actor'
            USING ERRCODE = '23514';
    END IF;

    IF original_transaction.transaction_type NOT IN ('INCOME', 'EXPENSE')
       OR original_transaction.reversal_of_id IS NOT NULL
       OR original_transaction.transfer_id IS NOT NULL THEN
        RAISE EXCEPTION 'Only an unreversed income or expense transaction can be reversed'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.account_id IS DISTINCT FROM original_transaction.account_id
       OR NEW.currency IS DISTINCT FROM original_transaction.currency
       OR NEW.amount IS DISTINCT FROM original_transaction.amount THEN
        RAISE EXCEPTION 'A full reversal must preserve the original account, currency, and exact amount'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.category_id IS NOT NULL
       OR NEW.transfer_id IS NOT NULL
       OR NEW.transfer_leg IS NOT NULL THEN
        RAISE EXCEPTION 'A reversal cannot be categorized or associated with a transfer'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER financial_transactions_validate_full_reversal
    BEFORE INSERT ON public.financial_transactions
    FOR EACH ROW EXECUTE FUNCTION public.enforce_full_transaction_reversal();

REVOKE EXECUTE ON FUNCTION public.enforce_full_transaction_reversal()
    FROM PUBLIC, nexofinanti_app;
