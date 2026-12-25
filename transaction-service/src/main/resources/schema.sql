CREATE TABLE IF NOT EXISTS transaction_history (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    destination_account_id UUID,
    type VARCHAR(16) NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX IF NOT EXISTS history_source_idx ON transaction_history(account_id, created_at);
CREATE INDEX IF NOT EXISTS history_destination_idx ON transaction_history(destination_account_id, created_at);
