CREATE TABLE health_measurements (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,recorded_by UUID NOT NULL REFERENCES users(id),updated_by UUID NOT NULL REFERENCES users(id),
 type VARCHAR(30) NOT NULL CHECK(type IN ('BLOOD_PRESSURE','HEART_RATE','TEMPERATURE')),
 primary_value NUMERIC(8,2) NOT NULL CHECK(primary_value>0),secondary_value NUMERIC(8,2),unit VARCHAR(10) NOT NULL,
 measured_at TIMESTAMP WITH TIME ZONE NOT NULL,notes VARCHAR(2000),UNIQUE(profile_id,type,measured_at),
 CHECK((type='BLOOD_PRESSURE' AND secondary_value IS NOT NULL AND secondary_value>0 AND secondary_value<=primary_value AND unit='mmHg') OR
 (type='HEART_RATE' AND secondary_value IS NULL AND unit='bpm') OR (type='TEMPERATURE' AND secondary_value IS NULL AND unit='C'))
);
CREATE INDEX idx_measurements_history ON health_measurements(profile_id,type,measured_at,id);
