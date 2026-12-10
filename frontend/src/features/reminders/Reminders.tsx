import { useState } from "react";
import { CareContent, CareForm, CarePanel, dateOffset, fieldText, instant, optional, pairs, vietnamTime } from "../../shared/ui/CareUi";
import { ConfirmationDialog, PageControls } from "../../shared/ui/ManagementUi";
import { careZone } from "../../app/api/profileCareApi";
import type { Appointment, Intake, IntakeStatus, Medication, ProfileCareApi } from "../../app/api/profileCareApi";
import { formatDate, useResource } from "../../shared/ui/ui";

const days = { MONDAY: "Thứ hai", TUESDAY: "Thứ ba", WEDNESDAY: "Thứ tư", THURSDAY: "Thứ năm",
  FRIDAY: "Thứ sáu", SATURDAY: "Thứ bảy", SUNDAY: "Chủ nhật" };
const confirmations: Record<IntakeStatus, string> = { TAKEN: "Đã uống", SKIPPED: "Bỏ qua", NOT_TAKEN: "Chưa uống" };
const doseStatus: Record<string, string> = { ...confirmations, PENDING: "Chờ xác nhận", UPCOMING: "Chưa đến giờ" };
const appointmentStatus = { SCHEDULED: "Đã đặt", CANCELLED: "Đã hủy", COMPLETED: "Đã hoàn thành" };
const appointmentEvents: Record<string, string> = { ...appointmentStatus, CREATED: "Đã tạo", UPDATED: "Đã sửa" };

function atZone(instant: string, zone: string) {
  return new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short", timeZone: zone }).format(new Date(instant));
}

function Dose({ row, id, zone, confirm }: { row: Intake; id?: string | null; zone?: string;
  confirm: (id: string, status: IntakeStatus) => Promise<void> }) {
  const label = row.status === "UPCOMING" && Date.parse(row.scheduledAt) <= Date.now()
    ? "Chưa có lần nhắc cho giờ này" : doseStatus[row.status] ?? row.status;
  return <>
    <strong>{row.medicineName} · {row.dosage}</strong>
    <p>{zone ? atZone(row.scheduledAt, zone) + " (" + zone + ")" : formatDate(row.scheduledAt)} · {label}</p>
    {id && row.status === "PENDING" && <CareForm title="Xác nhận lần nhắc" submitLabel="Xác nhận" fields={[
      { name: "status", label: "Kết quả", options: pairs(confirmations) },
    ]} save={(data) => confirm(id, fieldText(data, "status") as IntakeStatus)} />}
  </>;
}

export function Medications({ care, owner, initialId }: { care: ProfileCareApi; owner: boolean; initialId?: string }) {
  const schedules = useResource(care.reminders, [care]);
  const today = useResource(care.today, [care], 15_000);
  const [page, setPage] = useState(0);
  const history = useResource((signal) => care.intakeHistory(signal, page), [care, page]);
  const detail = useResource((signal) => initialId ? care.intake(initialId, signal) : Promise.resolve(null), [care, initialId]);
  const [draft, setDraft] = useState<Medication | "new">();
  const [stopping, setStopping] = useState<Medication>();
  const [frequency, setFrequency] = useState<"DAILY" | "WEEKLY">("DAILY");
  const [feedback, setFeedback] = useState("");
  const entry = draft === "new" ? undefined : draft;
  function refresh() { schedules.refresh(); today.refresh(); history.refresh(); detail.refresh(); }
  function edit(row?: Medication) { setDraft(row ?? "new"); setFrequency(row?.frequency ?? "DAILY"); }
  async function confirm(id: string, status: IntakeStatus) {
    try {
      const confirmed = await care.confirmIntake(id, status);
      setFeedback("Đã ghi nhận " + doseStatus[confirmed.status].toLowerCase() + ".");
    } finally { refresh(); }
  }

  return <div className="panel-stack">
    {feedback && <p role="status">{feedback}</p>}
    {initialId && <CarePanel title="Lần nhắc từ thông báo"><CareContent resource={detail}>{(row) =>
      row && <Dose row={row} id={row.id} confirm={confirm} />}</CareContent></CarePanel>}
    <CarePanel title="Lịch nhắc thuốc" action={owner && <button className="outline-button" onClick={() => edit()}>Thêm lịch nhắc</button>}>
      {owner && draft && <CareForm key={entry?.id ?? "new"} title={entry ? "Sửa lịch nhắc" : "Thêm lịch nhắc"} close={() => setDraft(undefined)} fields={[
        { name: "medicineName", label: "Tên thuốc", value: entry?.medicineName, max: 160, required: true },
        { name: "dosage", label: "Liều dùng đã ghi nhận", value: entry?.dosage, max: 300, required: true },
        { name: "instructions", label: "Hướng dẫn", type: "textarea", value: entry?.instructions, max: 2000 },
        { name: "startsOn", label: "Ngày bắt đầu", type: "date", required: true, value: entry?.startsOn ?? vietnamTime().slice(0, 10) },
        { name: "endsOn", label: "Ngày kết thúc", type: "date", value: entry?.endsOn },
        { name: "zoneId", label: "Múi giờ (IANA)", value: entry?.zoneId ?? careZone, required: true, max: 80 },
        { name: "times", label: "Giờ nhắc (HH:mm, cách nhau bằng dấu phẩy)", value: entry?.times.map((time) => time.slice(0, 5)).join(", ") ?? "08:00", required: true },
        { name: "enabled", label: "Bật lịch nhắc", type: "checkbox", value: entry?.enabled ?? true },
      ]} save={async (data) => {
        const times = fieldText(data, "times").split(",").map((part) => part.trim());
        if (times.length > 12 || times.some((time) => !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) || new Set(times).size !== times.length) {
          throw new Error("Nhập từ 1 đến 12 giờ khác nhau theo dạng HH:mm.");
        }
        const weekdays = frequency === "WEEKLY" ? data.getAll("weekdays").map(String) : [];
        if (frequency === "WEEKLY" && !weekdays.length) throw new Error("Chọn ít nhất một ngày trong tuần.");
        await care.saveReminder({ medicineName: fieldText(data, "medicineName"), dosage: fieldText(data, "dosage"),
          instructions: optional(data, "instructions"), startsOn: fieldText(data, "startsOn"), endsOn: optional(data, "endsOn"),
          zoneId: fieldText(data, "zoneId"), frequency, weekdays, times, enabled: data.has("enabled") }, entry?.id);
        setDraft(undefined); refresh();
      }}>
        <label>Lặp lại<select value={frequency} onChange={(event) => setFrequency(event.target.value as typeof frequency)}>
          <option value="DAILY">Hằng ngày</option><option value="WEEKLY">Hằng tuần</option></select></label>
        {frequency === "WEEKLY" && <div className="care-groups">{pairs(days).map(([id, label]) =>
          <label className="checkbox-field" key={id}><input type="checkbox" name="weekdays" value={id}
            defaultChecked={entry?.weekdays.includes(id)} />{label}</label>)}</div>}
      </CareForm>}
      <CareContent resource={schedules}>{(data) => !data.length ? <p>Chưa có lịch nhắc.</p> : <ul className="care-records">
        {data.map((row) => <li key={row.id}><strong>{row.medicineName} · {row.dosage}</strong>
          <p>{row.enabled ? "Đang bật" : "Đang tắt"} · {row.times.map((time) => time.slice(0, 5)).join(", ")} ({row.zoneId})</p>
          <p>{row.frequency === "DAILY" ? "Hằng ngày" : row.weekdays.map((day) => days[day as keyof typeof days] ?? day).join(", ")}
            {" · "}{row.startsOn}{row.endsOn && " đến " + row.endsOn}</p>
          {row.instructions && <p>{row.instructions}</p>}
          {owner && <div className="record-actions"><button className="outline-button" onClick={() => edit(row)}>Sửa lịch</button>
            <button className="button button-plain" onClick={() => setStopping(row)}>Ngừng lịch</button></div>}
        </li>)}
      </ul>}</CareContent>
    </CarePanel>
    <CarePanel title="Lần nhắc hôm nay"><CareContent resource={today}>{(data) => !data.length ? <p>Hôm nay chưa có lần nhắc.</p> :
      <ul className="care-records">{data.map((row) => <li key={row.reminderId + row.scheduledAt}>
        <Dose row={row} id={row.intakeId} zone={row.zoneId} confirm={confirm} />
      </li>)}</ul>}</CareContent></CarePanel>
    <CarePanel title="Lịch sử dùng thuốc"><CareContent resource={history}>{(data) => <>
      {!data.items.length && <p>Chưa có lịch sử.</p>}
      <ul className="care-records">{data.items.map((row) => <li key={row.id}><Dose row={row} id={row.id} confirm={confirm} /></li>)}</ul>
      <PageControls page={page} total={data.totalPages} select={setPage} />
    </>}</CareContent></CarePanel>
    {stopping && <ConfirmationDialog title="Ngừng lịch nhắc thuốc" action="Ngừng lịch" cancel={() => setStopping(undefined)}
      confirm={async () => { await care.stopReminder(stopping.id); refresh(); }}>
      <p>{stopping.medicineName}. Các lần nhắc đã ghi nhận vẫn còn trong lịch sử.</p>
    </ConfirmationDialog>}
  </div>;
}

export function Appointments({ care, owner, initialId }: { care: ProfileCareApi; owner: boolean; initialId?: string }) {
  const [upcoming, setUpcoming] = useState(!initialId);
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState(initialId ?? "");
  const [eventPage, setEventPage] = useState(0);
  const [draft, setDraft] = useState<Appointment | "new">();
  const [decision, setDecision] = useState<"CANCELLED" | "COMPLETED">();
  const list = useResource((signal) => care.appointments(signal, page, upcoming), [care, page, upcoming]);
  const detail = useResource((signal) => selected ? care.appointment(selected, signal) : Promise.resolve(null), [care, selected]);
  const history = useResource((signal) => selected ? care.appointmentHistory(selected, signal, eventPage) : Promise.resolve(null),
    [care, selected, eventPage]);
  const entry = draft === "new" ? undefined : draft;
  function open(id: string) { setSelected(id); setEventPage(0); }
  function refresh() { list.refresh(); detail.refresh(); history.refresh(); }

  return <div className="panel-stack">
    <CarePanel title="Lịch tái khám" action={owner && <button className="outline-button" onClick={() => setDraft("new")}>Thêm lịch hẹn</button>}>
      {owner && draft && <CareForm key={entry?.id ?? "new"} title={entry ? "Sửa lịch hẹn" : "Thêm lịch hẹn"} close={() => setDraft(undefined)}
        fields={[
          { name: "appointmentAt", label: "Thời điểm hẹn (giờ Việt Nam)", type: "datetime-local", step: 1, required: true,
            value: entry ? vietnamTime(entry.appointmentAt) : dateOffset(vietnamTime().slice(0, 10), 1) + "T08:00:00" },
          { name: "facility", label: "Cơ sở khám", required: true, max: 200, value: entry?.facility },
          { name: "specialty", label: "Chuyên khoa", max: 160, value: entry?.specialty },
          { name: "doctor", label: "Bác sĩ", max: 160, value: entry?.doctor },
          { name: "purpose", label: "Lý do tái khám", required: true, max: 2000, type: "textarea", value: entry?.purpose },
          { name: "remindBeforeMinutes", label: "Nhắc trước (phút)", type: "number", min: 0, max: 10080, required: true, value: entry?.remindBeforeMinutes ?? 60 },
          { name: "notes", label: "Ghi chú", type: "textarea", max: 2000, value: entry?.notes },
        ]} save={async (data) => {
          const saved = await care.saveAppointment({ appointmentAt: instant(fieldText(data, "appointmentAt"), entry?.appointmentAt), zoneId: entry?.zoneId ?? careZone,
            facility: fieldText(data, "facility"), specialty: optional(data, "specialty"), doctor: optional(data, "doctor"),
            purpose: fieldText(data, "purpose"), notes: optional(data, "notes"), remindBeforeMinutes: Number(fieldText(data, "remindBeforeMinutes")) }, entry?.id);
          open(saved.id); setDraft(undefined); refresh();
        }} />}
      <div className="care-groups"><button className="outline-button" aria-pressed={upcoming} onClick={() => { setUpcoming(true); setPage(0); }}>Sắp tới</button>
        <button className="outline-button" aria-pressed={!upcoming} onClick={() => { setUpcoming(false); setPage(0); }}>Tất cả và lịch sử</button></div>
      <CareContent resource={list}>{(data) => <>
        {!data.items.length && <p>Chưa có lịch tái khám trong danh sách.</p>}
        <ul className="care-records">{data.items.map((row) => <li key={row.id}>
          <strong>{row.facility}</strong><p>{atZone(row.appointmentAt, row.zoneId)} · {appointmentStatus[row.status]}</p>
          <button className="outline-button" onClick={() => open(row.id)}>Xem lịch hẹn</button>
        </li>)}</ul>
        <PageControls page={page} total={data.totalPages} select={setPage} />
      </>}</CareContent>
    </CarePanel>
    {selected && <CarePanel title="Chi tiết lịch tái khám"><CareContent resource={detail}>{(row) => row && <>
      <strong>{row.facility} · {appointmentStatus[row.status]}</strong>
      <p>{atZone(row.appointmentAt, row.zoneId)} ({row.zoneId}) · Nhắc trước {row.remindBeforeMinutes} phút</p>
      <p>{[row.specialty, row.doctor, row.purpose, row.notes].filter(Boolean).join(" · ")}</p>
      {owner && row.status === "SCHEDULED" && <div className="record-actions">
        <button className="outline-button" onClick={() => setDraft(row)}>Sửa lịch hẹn</button>
        <button className="button button-plain" onClick={() => setDecision("CANCELLED")}>Hủy lịch hẹn</button>
        {Date.parse(row.appointmentAt) <= Date.now() && <button className="outline-button" onClick={() => setDecision("COMPLETED")}>Hoàn thành</button>}
      </div>}
      {decision && <ConfirmationDialog title={decision === "CANCELLED" ? "Hủy lịch hẹn" : "Hoàn thành lịch hẹn"} action="Xác nhận"
        cancel={() => setDecision(undefined)} confirm={async () => {
          const saved = await care.setAppointmentStatus(row.id, decision);
          detail.update(() => saved); history.refresh(); list.refresh();
        }}><p>{row.facility} · {atZone(row.appointmentAt, row.zoneId)}</p></ConfirmationDialog>}
      <h3>Lịch sử cập nhật</h3>
      <CareContent resource={history}>{(data) => data && <>
        <ul className="care-records">{data.items.map((event) => <li key={event.createdAt + event.action}>
          {appointmentEvents[event.action] ?? event.action} · {formatDate(event.createdAt)}{event.notes && " · " + event.notes}
        </li>)}</ul>
        <PageControls page={eventPage} total={data.totalPages} select={setEventPage} />
      </>}</CareContent>
    </>}</CareContent></CarePanel>}
  </div>;
}

