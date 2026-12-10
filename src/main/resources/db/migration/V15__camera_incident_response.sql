ALTER TABLE emergency_contacts ADD COLUMN voice_consent BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE emergency_contacts ADD COLUMN camera_fallback BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE emergency_contacts ADD CONSTRAINT ck_camera_fallback_consent CHECK (NOT camera_fallback OR voice_consent);

ALTER TABLE family_face_templates ADD COLUMN enabled BOOLEAN DEFAULT TRUE NOT NULL;

ALTER TABLE camera_ai_alerts ADD COLUMN voice_state VARCHAR(24) DEFAULT 'NOT_REQUESTED' NOT NULL;
ALTER TABLE camera_ai_alerts ADD COLUMN identified_profile_id UUID REFERENCES care_profiles(id) ON DELETE SET NULL;
ALTER TABLE camera_ai_alerts ADD COLUMN scope_profile_id UUID;
ALTER TABLE camera_ai_alerts ADD COLUMN checked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE camera_ai_alerts ADD COLUMN checked_by UUID REFERENCES users(id) ON DELETE SET NULL;
ALTER TABLE camera_ai_alerts ADD COLUMN check_result VARCHAR(1000);

ALTER TABLE camera_ai_calls ADD COLUMN contact_name VARCHAR(120);
ALTER TABLE camera_ai_calls ADD COLUMN queued_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE camera_ai_calls ADD COLUMN submitted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE camera_ai_calls ADD COLUMN finished_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE camera_ai_calls ALTER COLUMN message SET DATA TYPE VARCHAR(800);

UPDATE camera_ai_alerts SET identified_profile_id = (SELECT i.profile_id FROM care_incidents i WHERE i.id=camera_ai_alerts.incident_id)
WHERE incident_id IS NOT NULL AND EXISTS (SELECT 1 FROM camera_ai_calls c WHERE c.alert_id=camera_ai_alerts.id);

ALTER TABLE care_notifications ALTER COLUMN profile_id DROP NOT NULL;
ALTER TABLE care_notifications DROP CONSTRAINT ck_notification_kind_v6;
ALTER TABLE care_notifications ADD CONSTRAINT ck_notification_kind_v15 CHECK (kind IN (
    'SOS_REQUESTED', 'SOS_ACKNOWLEDGED', 'SHIFT_ASSIGNED', 'HANDOVER_SUBMITTED', 'HANDOVER_ACCEPTED',
    'INCIDENT_OPENED', 'INCIDENT_STATUS_CHANGED', 'MEDICATION_DUE', 'APPOINTMENT_DUE', 'CAMERA_AI_ALERT'));
ALTER TABLE care_notifications ADD CONSTRAINT ck_notification_profile_scope CHECK (profile_id IS NOT NULL OR kind = 'CAMERA_AI_ALERT');
