CREATE TABLE chronic_conditions (
 id UUID PRIMARY KEY, created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
 recorded_by UUID NOT NULL REFERENCES users(id), updated_by UUID NOT NULL REFERENCES users(id),
 name VARCHAR(160) NOT NULL,
 diagnosed_on DATE,
 monitoring BOOLEAN NOT NULL,
 notes VARCHAR(2000),
 UNIQUE (id,profile_id)
);
CREATE INDEX idx_chronic_conditions_profile ON chronic_conditions(profile_id,created_at,id);

CREATE TABLE medical_histories (
 id UUID PRIMARY KEY, created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
 recorded_by UUID NOT NULL REFERENCES users(id), updated_by UUID NOT NULL REFERENCES users(id),
 name VARCHAR(160) NOT NULL,
 occurred_on DATE,
 treatment VARCHAR(2000),
 notes VARCHAR(2000),
 UNIQUE (id,profile_id)
);
CREATE INDEX idx_medical_histories_profile ON medical_histories(profile_id,created_at,id);

CREATE TABLE medical_allergies (
 id UUID PRIMARY KEY, created_at TIMESTAMP WITH TIME ZONE NOT NULL, updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
 recorded_by UUID NOT NULL REFERENCES users(id), updated_by UUID NOT NULL REFERENCES users(id),
 allergen VARCHAR(160) NOT NULL,
 allergy_type VARCHAR(80) NOT NULL,
 manifestations VARCHAR(2000),
 reported_severity VARCHAR(80) NOT NULL,
 notes VARCHAR(2000),
 UNIQUE (id,profile_id)
);
CREATE INDEX idx_medical_allergies_profile ON medical_allergies(profile_id,created_at,id);
CREATE TABLE medical_documents (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
 history_id UUID, original_name VARCHAR(255) NOT NULL,content_type VARCHAR(80) NOT NULL,
 storage_key VARCHAR(40) NOT NULL UNIQUE,sha256 VARCHAR(64) NOT NULL,size_bytes BIGINT NOT NULL CHECK(size_bytes>0),
 recorded_by UUID NOT NULL REFERENCES users(id), UNIQUE(profile_id,sha256), UNIQUE(id,profile_id),
 FOREIGN KEY(history_id,profile_id) REFERENCES medical_histories(id,profile_id)
);
CREATE INDEX idx_medical_documents_profile ON medical_documents(profile_id,created_at,id);
CREATE TABLE file_deletion_tasks (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 storage_key VARCHAR(40) NOT NULL UNIQUE
);
