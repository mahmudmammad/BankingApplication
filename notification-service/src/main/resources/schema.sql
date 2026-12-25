CREATE TABLE IF NOT EXISTS receipts (
    transaction_id UUID PRIMARY KEY,
    subject VARCHAR(100) NOT NULL,
    body VARCHAR(512) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX IF NOT EXISTS pending_receipts ON receipts(sent_at, next_attempt_at);
