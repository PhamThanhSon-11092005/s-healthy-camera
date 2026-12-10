export const careLabels = {
  diary: "Nhật ký", medical: "Hồ sơ sức khỏe", measurements: "Chỉ số sức khỏe", sos: "SOS",
  medications: "Nhắc thuốc", appointments: "Tái khám", shifts: "Ca chăm sóc", incidents: "Sự cố gia đình",
};

export type CareArea = keyof typeof careLabels;
export type CareRoute = { area: CareArea; profileId: string; resourceId?: string };

const idPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;

export function careHash(route: CareRoute) {
  return "#/care/" + [route.profileId, route.area, route.resourceId].filter(Boolean).join("/");
}

export function readCareRoute(): CareRoute | undefined {
  const parts = window.location.hash.slice(1).split("/");
  const [, prefix, profileId, area, resourceId] = parts;
  if (parts.length < 4 || parts.length > 5 || prefix !== "care" || !idPattern.test(profileId ?? "")
    || !Object.hasOwn(careLabels, area) || (resourceId !== undefined && !idPattern.test(resourceId))) return;
  return { area: area as CareArea, profileId, resourceId };
}

const targets: Record<string, CareArea> = {
  SOS_REQUESTED: "sos", SOS_ACKNOWLEDGED: "sos", INCIDENT_OPENED: "incidents", INCIDENT_STATUS_CHANGED: "incidents",
  MEDICATION_DUE: "medications", APPOINTMENT_DUE: "appointments", SHIFT_ASSIGNED: "shifts",
  HANDOVER_SUBMITTED: "shifts", HANDOVER_ACCEPTED: "shifts",
};

export function notificationRoute(kind: string, profileId: string, resourceId: string | null): CareRoute | undefined {
  const area = targets[kind];
  if (area && resourceId && idPattern.test(resourceId) && idPattern.test(profileId)) return { area, profileId, resourceId };
}

