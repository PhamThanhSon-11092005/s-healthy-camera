ALTER TABLE cameras ADD COLUMN connection_status VARCHAR(30) NOT NULL DEFAULT 'NOT_CONNECTED';
ALTER TABLE cameras ADD COLUMN last_checked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE cameras ADD COLUMN connection_error VARCHAR(200);
CREATE TABLE camera_view_grants (
 camera_id UUID NOT NULL REFERENCES cameras(id) ON DELETE CASCADE,
 user_id UUID NOT NULL REFERENCES users(id),
 PRIMARY KEY(camera_id,user_id)
);
CREATE TABLE camera_stream_sessions (
 id UUID PRIMARY KEY,
 camera_id UUID NOT NULL REFERENCES cameras(id) ON DELETE CASCADE,
 user_id UUID NOT NULL REFERENCES users(id),
 token_hash VARCHAR(64) NOT NULL,
 source_version VARCHAR(64) NOT NULL,
 started_at TIMESTAMP WITH TIME ZONE NOT NULL,
 expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
 ended_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_camera_session_active ON camera_stream_sessions(camera_id,expires_at);
