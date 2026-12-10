-- Keep the cleanup record even when a camera or viewing session is removed.
CREATE TABLE camera_webrtc_peers (
    stream_id UUID PRIMARY KEY,
    camera_id UUID NOT NULL,
    login_token_hash VARCHAR(64) NOT NULL,
    peer_secret UUID NOT NULL,
    closing BOOLEAN NOT NULL DEFAULT FALSE
);
