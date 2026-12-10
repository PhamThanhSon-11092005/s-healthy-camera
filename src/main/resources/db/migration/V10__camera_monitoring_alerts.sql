ALTER TABLE cameras ADD COLUMN monitor_enabled BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE cameras ADD COLUMN monitor_lease UUID;
ALTER TABLE cameras ADD COLUMN monitor_until TIMESTAMP WITH TIME ZONE;
ALTER TABLE cameras ADD COLUMN monitor_replay BOOLEAN DEFAULT FALSE NOT NULL;

CREATE TABLE camera_ai_alerts (
    id UUID PRIMARY KEY,
    camera_id UUID NOT NULL REFERENCES cameras(id) ON DELETE CASCADE,
    track_id UUID NOT NULL,
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('FALL', 'IMMOBILITY')),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    evidence TEXT NOT NULL,
    incident_id UUID REFERENCES care_incidents(id) ON DELETE SET NULL,
    continued_at TIMESTAMP WITH TIME ZONE,
    continuation_evidence TEXT,
    acknowledged_by UUID REFERENCES users(id) ON DELETE SET NULL,
    acknowledged_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX ix_camera_ai_alerts_camera ON camera_ai_alerts(camera_id, occurred_at DESC);

CREATE TABLE camera_ai_alert_events (
    id UUID PRIMARY KEY,
    alert_id UUID NOT NULL REFERENCES camera_ai_alerts(id) ON DELETE CASCADE
);

CREATE TABLE camera_ai_calls (
    id UUID PRIMARY KEY,
    alert_id UUID NOT NULL REFERENCES camera_ai_alerts(id) ON DELETE CASCADE,
    contact_id UUID REFERENCES emergency_contacts(id) ON DELETE SET NULL,
    attempt INTEGER NOT NULL,
    phone VARCHAR(20) NOT NULL,
    message VARCHAR(500) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('AWAITING_DIGIT', 'COMPLETED', 'NO_RESPONSE', 'CANCELLED')),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    confirmed_at TIMESTAMP WITH TIME ZONE,
    UNIQUE(alert_id, attempt)
);
CREATE INDEX ix_camera_ai_calls_pending ON camera_ai_calls(status, expires_at);
