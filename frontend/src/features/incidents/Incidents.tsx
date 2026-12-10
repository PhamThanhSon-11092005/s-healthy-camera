import { useState } from "react";
import type { FormEvent } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api, Profile } from "../../app/api/api";
import type { Incident, IncidentStatus, IncidentTransition } from "../../app/api/careTypes";
import { ConfirmationDialog, LoadError, PageControls } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";
import type { ProfileCareApi } from "../../app/api/profileCareApi";
import { IncidentEditor, IncidentEvidence } from "./IncidentEditing";

const statusLabels: Record<IncidentStatus, string> = {
  OPEN: "Chờ tiếp nhận", ACKNOWLEDGED: "Đã tiếp nhận", IN_PROGRESS: "Đang xử lý", RESOLVED: "Đã giải quyết", CLOSED: "Đã đóng",
};
const typeLabels: Record<Incident["type"], string> = {
  FALL: "Té ngã", IMMOBILITY: "Bất động", HEALTH: "Sức khỏe", OTHER: "Khác",
};
const nextStatus: Partial<Record<IncidentStatus, IncidentTransition["status"]>> = {
  ACKNOWLEDGED: "IN_PROGRESS", IN_PROGRESS: "RESOLVED", RESOLVED: "CLOSED",
};
const transitionLabels: Record<IncidentTransition["status"], string> = {
  IN_PROGRESS: "Bắt đầu xử lý", RESOLVED: "Xác nhận đã giải quyết", CLOSED: "Đóng sự cố",
};
type NameFor = (id: string | null) => string;

function IncidentDetail({ api, care, profile, incidentId, accountId, nameFor, onUpdated, onRefresh, onDeleted }: {
  api: Api; profile: Profile; incidentId: string; accountId: string; nameFor: NameFor;
  care: ProfileCareApi; onUpdated: (incident: Incident) => void; onRefresh: () => void; onDeleted: () => void;
}) {
  const detail = useResource((signal) => api.incident(profile.id, incidentId, signal), [api, profile.id, incidentId]);
  const [page, setPage] = useState(0);
  const history = useResource((signal) => api.incidentHistory(profile.id, incidentId, page, signal), [api, profile.id, incidentId, page]);
  const events = history.data?.page === page ? history.data : undefined;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");
  const [editing, setEditing] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const incident = detail.error ? undefined : detail.data;
  const owner = profile.ownerAccountId === accountId;
  const allowed = !!incident && (owner || incident.acknowledgedBy === accountId);
  const editable = incident?.status === "OPEN" && incident.source === "MANUAL" && (owner || incident.recordedBy === accountId);
  const next = incident && allowed ? nextStatus[incident.status] : undefined;

  async function update(action: () => Promise<Incident>) {
    if (busy) return;
    setBusy(true);
    setFeedback("");
    setError("");
    try {
      const saved = await action();
      detail.update(() => saved);
      onUpdated(saved);
      if (page !== 0) setPage(0);
      else history.refresh();
      setFeedback(`Trạng thái hiện tại: ${statusLabels[saved.status]}.`);
    } catch (error) {
      setError(errorMessage(error));
      if (error instanceof ApiError && [403, 404, 409].includes(error.status)) {
        detail.refresh();
        history.refresh();
        onRefresh();
      }
    } finally {
      setBusy(false);
    }
  }

  function transition(event: FormEvent<HTMLFormElement>, status: IncidentTransition["status"]) {
    event.preventDefault();
    const fields = new FormData(event.currentTarget);
    const result = String(fields.get("result") ?? "").trim() || null;
    const notes = String(fields.get("notes") ?? "").trim() || null;
    if (status === "RESOLVED" && !result) {
      setError("Nhập kết quả xử lý trước khi xác nhận đã giải quyết.");
      return;
    }
    void update(() => api.transitionIncident(profile.id, incidentId, { status, result, notes }));
  }

  return <div className="panel-stack">
    <section className="panel management-panel" aria-label="Chi tiết sự cố">
      <div className="panel-title"><h2>{incident?.title ?? "Chi tiết sự cố"}</h2>
        {incident && <span className="pill">{statusLabels[incident.status]}</span>}
      </div>
      {detail.error && <LoadError message={detail.error} retry={detail.refresh} />}
      {!detail.error && !incident && <p className="field-note" role="status">Đang tải chi tiết sự cố…</p>}
      {incident && <>
        <dl className="profile-details">
          <div><dt>Loại sự cố</dt><dd>{typeLabels[incident.type]}</dd></div>
          <div><dt>Thời điểm xảy ra</dt><dd>{formatDate(incident.occurredAt)}</dd></div>
          <div><dt>Vị trí</dt><dd>{incident.location || "Chưa ghi nhận"}</dd></div>
          <div><dt>Nguồn</dt><dd>{incident.source === "MANUAL" ? "Ghi nhận thủ công" : "Hệ thống"}</dd></div>
          <div><dt>Người ghi nhận</dt><dd>{nameFor(incident.recordedBy)}</dd></div>
          <div><dt>Người tiếp nhận</dt><dd>{incident.acknowledgedBy ? nameFor(incident.acknowledgedBy) : "Chưa tiếp nhận"}</dd></div>
          {incident.acknowledgedAt && <div><dt>Thời điểm tiếp nhận</dt><dd>{formatDate(incident.acknowledgedAt)}</dd></div>}
          {incident.important && <div><dt>Mức lưu ý</dt><dd>Quan trọng</dd></div>}
          <div className="profile-notes"><dt>Mô tả</dt><dd className="multiline">{incident.description}</dd></div>
          {incident.notes && <div className="profile-notes"><dt>Ghi chú</dt><dd className="multiline">{incident.notes}</dd></div>}
          {incident.result && <div className="profile-notes"><dt>Kết quả xử lý</dt><dd className="multiline">{incident.result}</dd></div>}
        </dl>
        {editable && (editing ? <IncidentEditor care={care} entry={incident} close={() => setEditing(false)}
          saved={(value) => { setEditing(false); detail.update(() => value); onUpdated(value); history.refresh(); }} /> :
          <div className="record-actions">
            <button className="outline-button" onClick={() => setEditing(true)}>Sửa sự cố</button>
            {owner && <button className="button button-plain" onClick={() => setDeleting(true)}>Xóa sự cố</button>}
          </div>)}
        {incident.status === "OPEN" && <button className="button profile-edit" disabled={busy}
          onClick={() => void update(() => api.acknowledgeIncident(profile.id, incidentId))}>{busy ? "Đang tiếp nhận…" : "Tiếp nhận sự cố"}</button>}
        {next && <form key={next} className="management-form" aria-label="Cập nhật tiến độ" onSubmit={(event) => transition(event, next)}>
          {next === "RESOLVED" && <label>Kết quả xử lý<textarea name="result" rows={3} maxLength={4000} required /></label>}
          <label>Ghi chú tiến độ (tùy chọn)<textarea name="notes" rows={2} maxLength={2000} /></label>
          <button type="submit" className="button" disabled={busy}>{busy ? "Đang cập nhật…" : transitionLabels[next]}</button>
        </form>}
        {incident.status !== "OPEN" && incident.status !== "CLOSED" && !allowed &&
          <p className="field-note">Chủ hồ sơ và người đã tiếp nhận có thể cập nhật tiến độ.</p>}
      </>}
      {error && <p className="inline-error" role="alert">{error}</p>}
      {feedback && <p className="success-text" role="status">{feedback}</p>}
    </section>
    {incident && <IncidentEvidence care={care} incidentId={incident.id} owner={owner} />}
    {incident && deleting && <ConfirmationDialog title="Xóa sự cố" action="Xóa sự cố"
      cancel={() => setDeleting(false)} confirm={async () => { await care.deleteIncident(incidentId); onDeleted(); }}>
      <p>{incident.title}</p>
    </ConfirmationDialog>}
    {incident && <section className="panel management-panel" aria-label="Lịch sử xử lý">
      <div className="panel-title"><h2>Lịch sử xử lý</h2></div>
      {history.error && <LoadError message={history.error} retry={history.refresh} />}
      {!history.error && !events && <p className="field-note" role="status">Đang tải lịch sử…</p>}
      {!history.error && events?.items.length === 0 && <p className="field-note">Chưa có lịch sử xử lý.</p>}
      {!history.error && !!events?.items.length && <ol className="record-list">
        {events.items.map((event) => <li className="record" key={event.id}>
          <div><strong>{event.fromStatus && `${statusLabels[event.fromStatus]} → `}{statusLabels[event.toStatus]}</strong>
            <p>{formatDate(event.createdAt)} · {nameFor(event.actorId)}</p>
            {event.notes && <p className="multiline">{event.notes}</p>}
          </div>
        </li>)}
      </ol>}
      <PageControls page={page} total={history.error ? undefined : events?.totalPages} select={setPage} />
    </section>}
  </div>;
}

export function Incidents({ api, care, profile, accountId, initialId }: {
  api: Api; care: ProfileCareApi; profile: Profile; accountId: string; initialId?: string;
}) {
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState(initialId ?? "");
  const [creating, setCreating] = useState(false);
  const list = useResource((signal) => api.incidents(profile.id, page, signal), [api, profile.id, page]);
  const members = useResource((signal) => api.caregivers(profile.id, signal), [api, profile.id]);
  const current = !list.error && list.data?.page === page ? list.data : undefined;
  const targetId = selectedId || current?.items[0]?.id;

  function nameFor(userId: string | null) {
    if (!userId) return "Hệ thống";
    const name = members.error ? undefined : members.data?.find((item) => item.userId === userId)?.fullName;
    return name ?? `Tài khoản ${userId}`;
  }

  return <div className="profile-layout">
    <section className="panel management-panel" aria-label="Danh sách sự cố">
      <div className="panel-title"><h2>{profile.fullName}</h2><button className="outline-button" onClick={() => setCreating(true)}>Ghi nhận thủ công</button></div>
      {creating && <IncidentEditor care={care} close={() => setCreating(false)} saved={(saved) => {
        setCreating(false); setSelectedId(saved.id); setPage(0); list.refresh();
      }} />}
      {list.error && <LoadError message={list.error} retry={list.refresh} />}
      {!list.error && !current && <p className="field-note" role="status">Đang tải sự cố…</p>}
      {current?.items.length === 0 && <p className="field-note">Hồ sơ chưa có sự cố được ghi nhận.</p>}
      {!!current?.items.length && <ul className="record-list">
        {current.items.map((item) => <li key={item.id}>
          <button className="profile-row incident-row" aria-pressed={item.id === targetId} onClick={() => setSelectedId(item.id)}>
            <strong>{item.title}</strong><span className="pill">{statusLabels[item.status]}</span>
            <small>{typeLabels[item.type]} · {formatDate(item.occurredAt)}</small>
            {item.location && <small>{item.location}</small>}
            {item.acknowledgedBy && <small>Tiếp nhận: {nameFor(item.acknowledgedBy)}</small>}
          </button>
        </li>)}
      </ul>}
      <PageControls page={page} total={current?.totalPages} select={(next) => { setSelectedId(""); setPage(next); }} />
    </section>
    {targetId && <IncidentDetail key={targetId} api={api} care={care} profile={profile} incidentId={targetId} accountId={accountId} nameFor={nameFor}
      onUpdated={list.refresh} onRefresh={list.refresh} onDeleted={() => { setSelectedId(""); setPage(0); list.refresh(); }} />}
  </div>;
}
