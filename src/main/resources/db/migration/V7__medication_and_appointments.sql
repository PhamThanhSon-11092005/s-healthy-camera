CREATE TABLE medication_reminders (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,recorded_by UUID NOT NULL REFERENCES users(id),
 medicine_name VARCHAR(160) NOT NULL,dosage VARCHAR(300) NOT NULL,instructions VARCHAR(2000),
 starts_on DATE NOT NULL,ends_on DATE,zone_id VARCHAR(80) NOT NULL,frequency VARCHAR(20) NOT NULL CHECK(frequency IN ('DAILY','WEEKLY')),
 weekdays INTEGER NOT NULL CHECK(weekdays BETWEEN 1 AND 127),enabled BOOLEAN NOT NULL,deleted BOOLEAN NOT NULL,
 CHECK(ends_on IS NULL OR ends_on>=starts_on),UNIQUE(id,profile_id)
);
CREATE INDEX idx_medication_profile ON medication_reminders(profile_id,deleted,created_at);
CREATE TABLE medication_reminder_times (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 reminder_id UUID NOT NULL REFERENCES medication_reminders(id) ON DELETE CASCADE,local_time TIME NOT NULL,next_due_at TIMESTAMP WITH TIME ZONE,
 UNIQUE(reminder_id,local_time)
);
CREATE INDEX idx_medication_due ON medication_reminder_times(next_due_at);
CREATE TABLE medication_intake_logs (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 medicine_name VARCHAR(160) NOT NULL,dosage VARCHAR(300) NOT NULL,
 reminder_id UUID NOT NULL,profile_id UUID NOT NULL,scheduled_at TIMESTAMP WITH TIME ZONE NOT NULL,
 status VARCHAR(20) NOT NULL CHECK(status IN ('PENDING','TAKEN','SKIPPED','NOT_TAKEN')),
 confirmed_by UUID REFERENCES users(id),confirmed_at TIMESTAMP WITH TIME ZONE,notes VARCHAR(2000),
 UNIQUE(reminder_id,scheduled_at),FOREIGN KEY(reminder_id,profile_id) REFERENCES medication_reminders(id,profile_id) ON DELETE CASCADE,
 CHECK((status='PENDING' AND confirmed_by IS NULL AND confirmed_at IS NULL) OR (status<>'PENDING' AND confirmed_by IS NOT NULL AND confirmed_at IS NOT NULL))
);
CREATE INDEX idx_intake_profile ON medication_intake_logs(profile_id,scheduled_at,id);
CREATE TABLE medical_appointments (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 profile_id UUID NOT NULL REFERENCES care_profiles(id) ON DELETE CASCADE,recorded_by UUID NOT NULL REFERENCES users(id),appointment_at TIMESTAMP WITH TIME ZONE NOT NULL,
 zone_id VARCHAR(80) NOT NULL,facility VARCHAR(200) NOT NULL,specialty VARCHAR(160),doctor VARCHAR(160),purpose VARCHAR(2000) NOT NULL,notes VARCHAR(2000),
 remind_before_minutes INTEGER NOT NULL CHECK(remind_before_minutes BETWEEN 0 AND 10080),reminder_at TIMESTAMP WITH TIME ZONE NOT NULL,reminder_sent_at TIMESTAMP WITH TIME ZONE,
 status VARCHAR(20) NOT NULL CHECK(status IN ('SCHEDULED','CANCELLED','COMPLETED'))
);
CREATE INDEX idx_appointment_due ON medical_appointments(status,reminder_at,reminder_sent_at);
CREATE INDEX idx_appointment_profile ON medical_appointments(profile_id,appointment_at,id);
CREATE TABLE appointment_events (
 id UUID PRIMARY KEY,created_at TIMESTAMP WITH TIME ZONE NOT NULL,updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
 appointment_id UUID NOT NULL REFERENCES medical_appointments(id) ON DELETE CASCADE,actor_id UUID NOT NULL REFERENCES users(id),action VARCHAR(30) NOT NULL,notes VARCHAR(2000)
);
