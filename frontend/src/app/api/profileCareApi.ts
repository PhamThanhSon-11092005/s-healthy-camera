import type { HistoryPage, Options } from "./api";
import type { Incident } from "./careTypes";

export const careZone = "Asia/Ho_Chi_Minh";
export type DiaryCategory = "MEAL" | "SLEEP" | "ACTIVITY" | "CONDITION" | "OTHER";
type Row = { id: string };
export type DiaryInput = { category: DiaryCategory; occurredAt: string; content: string };
export type DiaryEntry = DiaryInput & Row;
type DiarySummary = { totalEntries: number; entries: Record<DiaryCategory, DiaryEntry[]> };
export type MedicalGroup = "chronic-conditions" | "histories" | "allergies";
export type MedicalEntry = Row & {
  name?: string; diagnosedOn?: string; monitoring?: boolean; occurredOn?: string; treatment?: string;
  allergen?: string; allergyType?: string; manifestations?: string; reportedSeverity?: string; notes?: string;
};
export type DocumentEntry = Row & { originalName: string; sizeBytes: number; historyId: string | null; createdAt: string };
export type MeasurementType = "BLOOD_PRESSURE" | "HEART_RATE" | "TEMPERATURE";
export type MeasurementBucket = "DAY" | "WEEK" | "MONTH";
export type MeasurementInput = { type: MeasurementType; value: number; secondaryValue: number | null;
  unit: string; measuredAt: string; notes: string | null };
export type Measurement = MeasurementInput & Row & { recordedBy: string };
type Chart = { unit: string; points: { bucketStart: string; count: number; average: number; secondaryAverage: number | null }[] };
export type Sos = Row & { requestedBy: string; message: string; status: "OPEN" | "ACKNOWLEDGED";
  acknowledgedBy: string | null; acknowledgedAt: string | null; createdAt: string };
export type IncidentInput = Pick<Incident, "title" | "description" | "type" | "occurredAt" | "location" | "important" | "notes"> & { sosId: string | null };
export type IntakeStatus = "TAKEN" | "SKIPPED" | "NOT_TAKEN";
export type MedicationInput = { medicineName: string; dosage: string; instructions: string | null;
  startsOn: string; endsOn: string | null; zoneId: string; frequency: "DAILY" | "WEEKLY";
  weekdays: string[]; times: string[]; enabled: boolean };
export type Medication = MedicationInput & Row;
export type Intake = { reminderId: string; medicineName: string; dosage: string; scheduledAt: string; status: string };
export type TodayDose = Intake & { intakeId: string | null; zoneId: string };
export type AppointmentInput = { appointmentAt: string; zoneId: string; facility: string; specialty: string | null;
  doctor: string | null; purpose: string; notes: string | null; remindBeforeMinutes: number };
export type Appointment = AppointmentInput & Row & { status: "SCHEDULED" | "CANCELLED" | "COMPLETED" };
export type ShiftInput = { assigneeId: string; startsAt: string; endsAt: string; notes: string | null };
export type CareShift = ShiftInput & Row & { handoverLocked?: boolean };
export type Handover = Row & { targetShiftId: string; completedNotes: string; pendingNotes: string | null;
  status: "SUBMITTED" | "ACCEPTED"; acceptedAt: string | null };

export function profileCareApi(send: <T>(path: string, options?: Options) => Promise<T>, profileId: string) {
  const root = "/profiles/" + encodeURIComponent(profileId);
  const get = <T>(path: string, signal: AbortSignal, params: Record<string, string> = {}) =>
    send<T>(root + path + "?" + new URLSearchParams(params), { signal });
  const list = <T>(path: string, signal: AbortSignal, page: number, params: Record<string, string> = {}) =>
    get<HistoryPage<T>>(path, signal, { ...params, page: String(page) });
  const save = <T>(path: string, body: unknown, id?: string) =>
    send<T>(root + path + (id ? "/" + encodeURIComponent(id) : ""), { method: id ? "PUT" : "POST", body });
  const remove = (path: string, id: string) => send<void>(root + path + "/" + encodeURIComponent(id), { method: "DELETE" });
  const diary = "/diary-entries", measurements = "/health-measurements", medical = "/medical/",
    documents = medical + "documents", sos = "/sos-requests", incidents = "/incidents",
    reminders = "/medication-reminders", intakes = "/medication-intakes", appointments = "/appointments", shifts = "/shifts";
  const item = (path: string, id: string) => path + "/" + encodeURIComponent(id);

  return {
    diary: (signal: AbortSignal, date: string) => get<DiarySummary>(diary + "/daily-summary", signal, { date, zoneId: careZone }),
    saveDiary: (body: DiaryInput, id?: string) => save<DiaryEntry>(diary, body, id),
    deleteDiary: (id: string) => remove(diary, id),
    medical: (group: MedicalGroup, signal: AbortSignal) => get<MedicalEntry[]>(medical + group, signal),
    saveMedical: (group: MedicalGroup, body: object, id?: string) => save<MedicalEntry>(medical + group, body, id),
    deleteMedical: (group: MedicalGroup, id: string) => remove(medical + group, id),
    documents: (signal: AbortSignal, page: number, size?: number) =>
      list<DocumentEntry>(documents, signal, page, size ? { size: String(size) } : {}),
    document: (id: string, signal: AbortSignal) => get<DocumentEntry>(item(documents, id), signal),
    upload: (file: File) => {
      const body = new FormData();
      body.set("file", file);
      return save<DocumentEntry>(documents, body);
    },
    download: (id: string) => send<Blob>(root + item(documents, id) + "/download", { blob: true }),
    deleteDocument: (id: string) => remove(documents, id),
    measurements: (type: MeasurementType, from: string, to: string, signal: AbortSignal, page: number) =>
      list<Measurement>(measurements, signal, page, { type, from: from + "T00:00:00+07:00", to: to + "T23:59:59.999999+07:00" }),
    chart: (type: MeasurementType, from: string, to: string, bucket: MeasurementBucket, signal: AbortSignal) =>
      get<Chart>(measurements + "/chart", signal, { type, from, to, zoneId: careZone, bucket }),
    saveMeasurement: (body: MeasurementInput, id?: string) => save<Measurement>(measurements, body, id),
    deleteMeasurement: (id: string) => remove(measurements, id),
    sos: (signal: AbortSignal, page: number) => list<Sos>(sos, signal, page),
    getSos: (id: string, signal: AbortSignal) => get<Sos>(item(sos, id), signal),
    sendSos: (message: string, requestId: string) => send<Sos>(root + sos, { method: "POST", body: { message }, requestId }),
    acceptSos: (id: string) => save<Sos>(item(sos, id) + "/acknowledge", undefined),
    saveIncident: (body: IncidentInput, id?: string) => save<Incident>(incidents, body, id),
    deleteIncident: (id: string) => remove(incidents, id),
    evidence: (id: string, signal: AbortSignal) => get<{ documentId: string; linkedAt: string }[]>(item(incidents, id) + "/evidence", signal),
    attachEvidence: (id: string, documentId: string) => send<void>(root + item(incidents, id) + "/evidence",
      { method: "POST", body: { documentId }, noContent: true }),
    detachEvidence: (id: string, documentId: string) => remove(item(incidents, id) + "/evidence", documentId),
    reminders: (signal: AbortSignal) => get<Medication[]>(reminders, signal),
    saveReminder: (body: MedicationInput, id?: string) => save<Medication>(reminders, body, id),
    stopReminder: (id: string) => remove(reminders, id),
    today: (signal: AbortSignal) => get<TodayDose[]>(reminders + "/today", signal),
    intakeHistory: (signal: AbortSignal, page: number) => list<Intake & Row>(intakes, signal, page),
    intake: (id: string, signal: AbortSignal) => get<Intake & Row>(item(intakes, id), signal),
    confirmIntake: (id: string, status: IntakeStatus) =>
      send<Intake>(root + item(intakes, id) + "/confirmation", { method: "PUT", body: { status } }),
    appointments: (signal: AbortSignal, page: number, upcoming: boolean) =>
      list<Appointment>(appointments + (upcoming ? "/upcoming" : ""), signal, page),
    appointment: (id: string, signal: AbortSignal) => get<Appointment>(item(appointments, id), signal),
    appointmentHistory: (id: string, signal: AbortSignal, page: number) =>
      list<{ action: string; notes: string | null; createdAt: string }>(item(appointments, id) + "/history", signal, page),
    saveAppointment: (body: AppointmentInput, id?: string) => save<Appointment>(appointments, body, id),
    setAppointmentStatus: (id: string, status: "CANCELLED" | "COMPLETED") =>
      send<Appointment>(root + item(appointments, id) + "/status", { method: "PUT", body: { status } }),
    shifts: (signal: AbortSignal, page: number) => list<CareShift>(shifts, signal, page),
    handoverTargets: async (signal: AbortSignal, from: string, page: number) => {
      const result = await list<CareShift>(shifts, signal, page, { from });
      return { ...result, items: result.items.filter((shift) => Date.parse(shift.startsAt) >= Date.parse(from)) };
    },
    shift: (id: string, signal: AbortSignal) => get<CareShift>(item(shifts, id), signal),
    saveShift: (body: ShiftInput, id?: string) => save<CareShift>(shifts, body, id),
    deleteShift: (id: string) => remove(shifts, id),
    handover: (id: string, signal: AbortSignal) => get<Handover>(item(shifts, id) + "/handover", signal),
    sendHandover: (id: string, body: object) => save<Handover>(item(shifts, id) + "/handover", body),
    acceptHandover: (id: string) => save<Handover>(item(shifts, id) + "/handover/accept", undefined),
  };
}
export type ProfileCareApi = ReturnType<typeof profileCareApi>;

