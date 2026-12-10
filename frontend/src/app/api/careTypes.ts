export type AddressInput = {
  addressLine: string;
  ward: string;
  province: string;
  countryCode: string;
  latitude: number | null;
  longitude: number | null;
};

export type Address = AddressInput & { id: string; profileId: string };

export type Caregiver = {
  userId: string;
  fullName: string;
  email: string;
  role: "OWNER" | "CAREGIVER";
};

export type CameraInput = {
  name: string;
  streamUrl: string;
  username: string | null;
  password: string | null;
  enabled: boolean;
};

export type IncidentStatus = "OPEN" | "ACKNOWLEDGED" | "IN_PROGRESS" | "RESOLVED" | "CLOSED";

export type Incident = {
  id: string;
  profileId: string;
  title: string;
  type: "FALL" | "IMMOBILITY" | "HEALTH" | "OTHER";
  description: string;
  occurredAt: string;
  location: string | null;
  source: "MANUAL" | "SYSTEM";
  status: IncidentStatus;
  important: boolean;
  recordedBy: string | null;
  acknowledgedBy: string | null;
  acknowledgedAt: string | null;
  result: string | null;
  notes: string | null;
  sosId: string | null;
};

export type IncidentEvent = {
  id: string;
  actorId: string | null;
  fromStatus: IncidentStatus | null;
  toStatus: IncidentStatus;
  notes: string | null;
  createdAt: string;
};

export type IncidentTransition = {
  status: Exclude<IncidentStatus, "OPEN" | "ACKNOWLEDGED">;
  result: string | null;
  notes: string | null;
};
