ALTER TABLE camera_ai_calls ADD COLUMN provider VARCHAR(10) DEFAULT 'mock' NOT NULL;
ALTER TABLE camera_ai_calls ADD COLUMN provider_state VARCHAR(14) DEFAULT 'MOCK' NOT NULL;
ALTER TABLE camera_ai_calls ADD COLUMN provider_call_sid VARCHAR(34);
CREATE UNIQUE INDEX uq_camera_ai_calls_provider_sid ON camera_ai_calls(provider_call_sid);
CREATE INDEX ix_camera_ai_calls_provider_state ON camera_ai_calls(provider, provider_state, expires_at);

