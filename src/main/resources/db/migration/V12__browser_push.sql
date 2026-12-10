CREATE TABLE browser_push_subscriptions (
    id UUID PRIMARY KEY,
    session_hash VARCHAR(64) NOT NULL UNIQUE REFERENCES auth_sessions(token_hash) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    endpoint_hash VARCHAR(64) NOT NULL UNIQUE,
    endpoint_encrypted VARCHAR(4096) NOT NULL
);
CREATE INDEX ix_browser_push_user ON browser_push_subscriptions(user_id);

CREATE TABLE browser_push_deliveries (
    notification_id UUID NOT NULL REFERENCES care_notifications(id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL REFERENCES browser_push_subscriptions(id) ON DELETE CASCADE,
    status VARCHAR(12) NOT NULL,
    attempt INTEGER NOT NULL DEFAULT 0,
    due_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (notification_id, subscription_id)
);
CREATE INDEX ix_browser_push_delivery_due ON browser_push_deliveries(status, due_at);

