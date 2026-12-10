ALTER TABLE sos_requests ADD COLUMN submission_id UUID;
ALTER TABLE sos_requests ADD CONSTRAINT uq_sos_submission UNIQUE (profile_id, requested_by, submission_id);

