CREATE TABLE IF NOT EXISTS customers (
    id UUID PRIMARY KEY,
    display_name TEXT NOT NULL
);
ALTER TABLE customers ADD COLUMN IF NOT EXISTS owner_subject VARCHAR(255);
CREATE UNIQUE INDEX IF NOT EXISTS customers_owner_idx ON customers(owner_subject);
