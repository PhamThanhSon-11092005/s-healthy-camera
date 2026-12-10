CREATE TABLE profile_caregivers (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    UNIQUE (profile_id, user_id)
);
CREATE INDEX idx_caregivers_user ON profile_caregivers(user_id);

CREATE TABLE sos_requests (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    requested_by UUID NOT NULL REFERENCES users(id),
    message VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('OPEN', 'ACKNOWLEDGED')),
    acknowledged_by UUID REFERENCES users(id),
    acknowledged_at TIMESTAMP WITH TIME ZONE,
    CHECK ((status = 'OPEN' AND acknowledged_by IS NULL AND acknowledged_at IS NULL)
        OR (status = 'ACKNOWLEDGED' AND acknowledged_by IS NOT NULL AND acknowledged_at IS NOT NULL))
);
CREATE INDEX idx_sos_profile_time ON sos_requests(profile_id, created_at, id);

CREATE TABLE care_shifts (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    assignee_id UUID NOT NULL REFERENCES users(id),
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    notes VARCHAR(2000),
    CHECK (ends_at > starts_at),
    UNIQUE (id, profile_id)
);
CREATE INDEX idx_shifts_profile_time ON care_shifts(profile_id, starts_at);
CREATE INDEX idx_shifts_assignee ON care_shifts(assignee_id);

CREATE TABLE care_handovers (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL,
    source_shift_id UUID NOT NULL UNIQUE,
    target_shift_id UUID NOT NULL UNIQUE,
    submitted_by UUID NOT NULL REFERENCES users(id),
    completed_notes VARCHAR(2000) NOT NULL,
    pending_notes VARCHAR(2000),
    accepted_by UUID REFERENCES users(id),
    accepted_at TIMESTAMP WITH TIME ZONE,
    CHECK (source_shift_id <> target_shift_id),
    CHECK ((accepted_by IS NULL AND accepted_at IS NULL) OR (accepted_by IS NOT NULL AND accepted_at IS NOT NULL)),
    FOREIGN KEY (source_shift_id, profile_id) REFERENCES care_shifts(id, profile_id) ON DELETE CASCADE,
    FOREIGN KEY (target_shift_id, profile_id) REFERENCES care_shifts(id, profile_id) ON DELETE CASCADE
);

CREATE TABLE care_notifications (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
    recipient_id UUID NOT NULL REFERENCES users(id),
    kind VARCHAR(30) NOT NULL CHECK (kind IN ('SOS_REQUESTED', 'SOS_ACKNOWLEDGED', 'SHIFT_ASSIGNED', 'HANDOVER_SUBMITTED', 'HANDOVER_ACCEPTED')),
    resource_id UUID NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX idx_notifications_recipient_time ON care_notifications(recipient_id, created_at, id);
