CREATE TABLE IF NOT EXISTS audit_log (
    event_id UUID PRIMARY KEY,
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actor VARCHAR(255) NOT NULL,
    action VARCHAR(40) NOT NULL,
    resource_id UUID,
    outcome VARCHAR(16) NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS audit_pending_idx ON audit_log(published_at, occurred_at);
CREATE INDEX IF NOT EXISTS audit_resource_idx ON audit_log(resource_id, occurred_at);
