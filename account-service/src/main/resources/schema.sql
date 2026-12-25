CREATE TABLE IF NOT EXISTS accounts (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL,
    account_number VARCHAR(32) NOT NULL UNIQUE,
    balance NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (balance >= 0),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'AZN'),
    account_type VARCHAR(16) NOT NULL CHECK (account_type IN ('CURRENT', 'SAVINGS')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS accounts_customer_id_idx ON accounts(customer_id);

ALTER TABLE accounts ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0 NOT NULL;

CREATE TABLE IF NOT EXISTS account_transactions (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES accounts(id),
    destination_account_id UUID REFERENCES accounts(id),
    request_key VARCHAR(128) NOT NULL,
    type VARCHAR(16) NOT NULL CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    UNIQUE (account_id, request_key),
    CHECK ((type = 'TRANSFER') = (destination_account_id IS NOT NULL)),
    CHECK (account_id <> destination_account_id)
);

CREATE INDEX IF NOT EXISTS transactions_destination_idx ON account_transactions(destination_account_id);
CREATE TABLE IF NOT EXISTS transaction_outbox (
    transaction_id UUID PRIMARY KEY REFERENCES account_transactions(id),
    payload TEXT NOT NULL,
    queued_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS transaction_outbox_queue_idx ON transaction_outbox(queued_at);
