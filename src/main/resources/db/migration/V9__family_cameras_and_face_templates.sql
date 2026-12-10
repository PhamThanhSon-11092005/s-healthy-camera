ALTER TABLE cameras ALTER COLUMN profile_id DROP NOT NULL;

-- Existing viewers keep the same access boundary after the camera moves to the family.
ALTER TABLE camera_view_grants ADD COLUMN legacy_profile_id UUID;
DELETE FROM camera_view_grants
WHERE NOT EXISTS (
    SELECT 1 FROM cameras c JOIN profile_caregivers p ON p.profile_id = c.profile_id
    WHERE c.id = camera_view_grants.camera_id AND p.user_id = camera_view_grants.user_id
);
UPDATE camera_view_grants SET legacy_profile_id =
    (SELECT profile_id FROM cameras WHERE id = camera_view_grants.camera_id);
ALTER TABLE camera_view_grants ADD CONSTRAINT fk_camera_grant_legacy_membership
    FOREIGN KEY (legacy_profile_id, user_id) REFERENCES profile_caregivers(profile_id, user_id) ON DELETE CASCADE;
UPDATE cameras SET profile_id = NULL;

CREATE TABLE family_face_templates (
    profile_id UUID PRIMARY KEY REFERENCES care_profiles(id) ON DELETE CASCADE,
    descriptor_encrypted VARCHAR(4096) NOT NULL
);
