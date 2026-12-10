CREATE TABLE users (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    full_name VARCHAR(120) NOT NULL
);

CREATE TABLE auth_sessions (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_sessions_user ON auth_sessions(user_id);
CREATE INDEX idx_sessions_expiry ON auth_sessions(expires_at);

CREATE TABLE care_profiles (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id),
    full_name VARCHAR(120) NOT NULL,
    date_of_birth DATE NOT NULL,
    age_group VARCHAR(20) NOT NULL CHECK (age_group IN ('ELDERLY','CHILD','ADULT')),
    gender VARCHAR(20) NOT NULL CHECK (gender IN ('MALE','FEMALE','OTHER','UNSPECIFIED')),
    medical_notes VARCHAR(2000),
    UNIQUE (id, owner_id)
);
CREATE INDEX idx_profiles_owner ON care_profiles(owner_id);

CREATE TABLE monitoring_addresses (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL UNIQUE REFERENCES care_profiles(id) ON DELETE CASCADE,
    address_line VARCHAR(300) NOT NULL,
    ward VARCHAR(120) NOT NULL,
    province VARCHAR(120) NOT NULL,
    country_code VARCHAR(2) NOT NULL,
    latitude DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180),
    CHECK ((latitude IS NULL AND longitude IS NULL) OR (latitude IS NOT NULL AND longitude IS NOT NULL))
);

CREATE TABLE emergency_contacts (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    full_name VARCHAR(120) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    relationship VARCHAR(80) NOT NULL,
    priority INTEGER NOT NULL CHECK (priority BETWEEN 1 AND 100)
);
CREATE INDEX idx_contacts_profile_priority ON emergency_contacts(profile_id, priority);

CREATE TABLE cameras (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    owner_id UUID NOT NULL REFERENCES users(id),
    profile_id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    stream_url_encrypted VARCHAR(4096) NOT NULL,
    username_encrypted VARCHAR(1024),
    password_encrypted VARCHAR(2048),
    enabled BOOLEAN NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('NOT_CONNECTED', 'DISABLED')),
    FOREIGN KEY (profile_id, owner_id) REFERENCES care_profiles(id, owner_id) ON DELETE CASCADE
);
CREATE INDEX idx_cameras_owner ON cameras(owner_id);
CREATE INDEX idx_cameras_profile ON cameras(profile_id);
