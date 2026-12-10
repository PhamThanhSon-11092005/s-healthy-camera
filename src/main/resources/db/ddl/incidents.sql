ALTER TABLE sos_requests ADD CONSTRAINT uq_sos_profile UNIQUE(id,profile_id);
CREATE TABLE care_incidents (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,
 title VARCHAR(160) NOT NULL,type VARCHAR(30) NOT NULL CHECK(type IN ('FALL','IMMOBILITY','HEALTH','OTHER')),
 description VARCHAR(4000) NOT NULL,occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,location VARCHAR(300),
 source VARCHAR(20) NOT NULL CHECK(source IN ('MANUAL','SYSTEM')),status VARCHAR(20) NOT NULL CHECK(status IN ('OPEN','ACKNOWLEDGED','IN_PROGRESS','RESOLVED','CLOSED')),
 recorded_by UUID REFERENCES users(id),acknowledged_by UUID REFERENCES users(id),acknowledged_at TIMESTAMP WITH TIME ZONE,
 result VARCHAR(4000),notes VARCHAR(2000),important BOOLEAN NOT NULL,sos_id UUID UNIQUE,request_id UUID,
 UNIQUE(id,profile_id),UNIQUE(profile_id,request_id),FOREIGN KEY(sos_id,profile_id) REFERENCES sos_requests(id,profile_id) ON DELETE CASCADE,
 CHECK((acknowledged_by IS NULL AND acknowledged_at IS NULL AND status='OPEN') OR (acknowledged_by IS NOT NULL AND acknowledged_at IS NOT NULL AND status<>'OPEN'))
);
CREATE INDEX idx_incident_history ON care_incidents(profile_id,occurred_at,id);
CREATE TABLE incident_events (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 incident_id UUID NOT NULL REFERENCES care_incidents(id) ON DELETE CASCADE,actor_id UUID REFERENCES users(id),
 from_status VARCHAR(20),to_status VARCHAR(20) NOT NULL,notes VARCHAR(4000)
);
CREATE INDEX idx_incident_events ON incident_events(incident_id,created_at,id);
CREATE TABLE incident_evidence (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 incident_id UUID NOT NULL,profile_id UUID NOT NULL,document_id UUID NOT NULL,
 UNIQUE(incident_id,document_id),FOREIGN KEY(incident_id,profile_id) REFERENCES care_incidents(id,profile_id) ON DELETE CASCADE,
 FOREIGN KEY(document_id,profile_id) REFERENCES medical_documents(id,profile_id) ON DELETE CASCADE
);
