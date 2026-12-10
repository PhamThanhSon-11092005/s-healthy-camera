-- Monitoring should start enabled for all current and future cameras.
ALTER TABLE cameras ALTER COLUMN monitor_enabled SET DEFAULT TRUE;
UPDATE cameras SET monitor_enabled = TRUE WHERE monitor_enabled = FALSE;
