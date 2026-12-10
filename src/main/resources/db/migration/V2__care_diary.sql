CREATE TABLE care_diary_entries (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    recorded_by UUID NOT NULL REFERENCES users(id),
    updated_by UUID NOT NULL REFERENCES users(id),
    category VARCHAR(20) NOT NULL CHECK (category IN ('MEAL', 'SLEEP', 'ACTIVITY', 'CONDITION', 'OTHER')),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    content VARCHAR(2000) NOT NULL
);
CREATE INDEX idx_diary_profile_time ON care_diary_entries(profile_id, occurred_at, created_at, id);
