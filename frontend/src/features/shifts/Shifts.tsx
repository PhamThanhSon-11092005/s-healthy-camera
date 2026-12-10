import { useState } from "react";
import type { Api, Profile } from "../../app/api/api";
import type { CareShift, ProfileCareApi } from "../../app/api/profileCareApi";
import { CareContent, CareForm, CarePanel, fieldText, instant, optional, vietnamTime } from "../../shared/ui/CareUi";
import { ConfirmationDialog, PageControls } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";

export function Shifts({ care, api, profile, accountId, initialId }: {
  care: ProfileCareApi; api: Api; profile: Profile; accountId: string; initialId?: string;
}) {
  const owner = profile.ownerAccountId === accountId;
  const [page, setPage] = useState(0);
  const [targetPage, setTargetPage] = useState(0);
  const [selected, setSelected] = useState(initialId ?? "");
  const [draft, setDraft] = useState<CareShift | "new">();
  const [deleting, setDeleting] = useState<CareShift>();
  const list = useResource((signal) => care.shifts(signal, page), [care, page]);
  const detail = useResource((signal) => selected ? care.shift(selected, signal) : Promise.resolve(null), [care, selected]);
  const handover = useResource((signal) => selected ? care.handover(selected, signal) : Promise.resolve(null), [care, selected]);
  const members = useResource((signal) => api.caregivers(profile.id, signal), [api, profile.id]);
  const row = detail.error ? undefined : detail.data ?? undefined;
  const targetId = handover.data?.targetShiftId;
  const target = useResource((signal) => targetId ? care.shift(targetId, signal) : Promise.resolve(null), [care, targetId]);
  const endsAt = row?.endsAt;
  const available = useResource((signal) => row?.assigneeId === accountId && handover.status === 404 && endsAt
    ? care.handoverTargets(signal, endsAt, targetPage) : Promise.resolve(null), [care, accountId, row?.id, endsAt, handover.status, targetPage]);
  const entry = draft === "new" ? undefined : draft;
  const nameFor = (id: string) => members.data?.find((person) => person.userId === id)?.fullName ?? "Thành viên chăm sóc";
  function open(id: string) { setSelected(id); setTargetPage(0); }
  function refresh() { list.refresh(); detail.refresh(); handover.refresh(); }

  return <div className="panel-stack">
    <CarePanel title="Ca chăm sóc" action={owner && <button className="outline-button" onClick={() => setDraft("new")}>Phân ca</button>}>
      {owner && draft && <CareContent resource={members}>{(users) =>
        <CareForm key={entry?.id ?? "new"} title={entry ? "Sửa ca chăm sóc" : "Phân ca mới"} close={() => setDraft(undefined)}
          fields={[
            { name: "assigneeId", label: "Người phụ trách", options: users.map((user) => [user.userId, user.fullName]),
              value: entry?.assigneeId ?? users[0]?.userId, required: true },
            { name: "startsAt", label: "Bắt đầu (giờ Việt Nam)", type: "datetime-local", step: 1, required: true,
              value: entry ? vietnamTime(entry.startsAt) : vietnamTime() },
            { name: "endsAt", label: "Kết thúc (giờ Việt Nam)", type: "datetime-local", step: 1, required: true,
              value: entry ? vietnamTime(entry.endsAt) : vietnamTime(new Date(Date.now() + 3600_000)) },
            { name: "notes", label: "Nội dung ca", type: "textarea", max: 2000, value: entry?.notes },
          ]} save={async (data) => {
            const saved = await care.saveShift({ assigneeId: fieldText(data, "assigneeId"), startsAt: instant(fieldText(data, "startsAt"), entry?.startsAt),
              endsAt: instant(fieldText(data, "endsAt"), entry?.endsAt), notes: optional(data, "notes") }, entry?.id);
            open(saved.id); setDraft(undefined); refresh();
          }} />}
      </CareContent>}
      <CareContent resource={list}>{(data) => <>
        {!data.items.length && <p>Chưa có ca chăm sóc.</p>}
        <ul className="care-records">{data.items.map((shift) => <li key={shift.id}>
          <strong>{nameFor(shift.assigneeId)}</strong><p>{formatDate(shift.startsAt)} đến {formatDate(shift.endsAt)}</p>
          <button className="outline-button" onClick={() => open(shift.id)}>Xem ca chăm sóc</button>
        </li>)}</ul>
        <PageControls page={page} total={data.totalPages} select={setPage} />
      </>}</CareContent>
    </CarePanel>
    {selected && <CarePanel title="Chi tiết ca và bàn giao"><CareContent resource={detail}>{(shift) => shift && <>
      <strong>{nameFor(shift.assigneeId)}</strong><p>{formatDate(shift.startsAt)} đến {formatDate(shift.endsAt)}</p>
      {shift.notes && <p>{shift.notes}</p>}
      {owner && !shift.handoverLocked && <div className="record-actions">
        <button className="outline-button" onClick={() => setDraft(shift)}>Sửa ca</button>
        <button className="button button-plain" onClick={() => setDeleting(shift)}>Xóa ca</button></div>}
      {handover.status === 404 ? <>
        <p>Ca này chưa gửi bàn giao.</p>
        {shift.assigneeId === accountId && <CareContent resource={available}>{(next) => next && <>
          {next.items.length === 0 ? <p>Chưa có ca tiếp theo đủ điều kiện.</p> : <CareForm key={targetPage} title="Gửi bàn giao" submitLabel="Gửi bàn giao"
            fields={[
              { name: "targetShiftId", label: "Ca nhận bàn giao", required: true, value: next.items[0].id,
                options: next.items.map((item) => [item.id, nameFor(item.assigneeId) + " · " + formatDate(item.startsAt)]) },
              { name: "completedNotes", label: "Việc đã làm", type: "textarea", required: true, max: 2000 },
              { name: "pendingNotes", label: "Việc cần tiếp tục", type: "textarea", max: 2000 },
            ]} save={async (data) => {
              const saved = await care.sendHandover(shift.id, { targetShiftId: fieldText(data, "targetShiftId"),
                completedNotes: fieldText(data, "completedNotes"), pendingNotes: optional(data, "pendingNotes") });
              handover.update(() => saved);
            }} />}
          <PageControls page={targetPage} total={next.totalPages} select={setTargetPage} />
        </>}</CareContent>}
      </> : <CareContent resource={handover}>{(value) => value && <>
        <p>{value.status === "ACCEPTED" ? "Đã nhận bàn giao" : "Chờ nhận bàn giao"}</p>
        <p>Việc đã làm · {value.completedNotes}</p>{value.pendingNotes && <p>Việc cần tiếp tục · {value.pendingNotes}</p>}
        <CareContent resource={target}>{(receiving) => receiving && <p>Ca nhận · {nameFor(receiving.assigneeId)} · {formatDate(receiving.startsAt)}</p>}</CareContent>
        {target.data?.assigneeId === accountId && value.status === "SUBMITTED" &&
          <CareForm title="Xác nhận bàn giao" fields={[]} submitLabel="Nhận bàn giao" save={async () => {
            const saved = await care.acceptHandover(shift.id); handover.update(() => saved);
          }} />}
      </>}</CareContent>}
    </>}</CareContent></CarePanel>}
    {deleting && <ConfirmationDialog title="Xóa ca chăm sóc" action="Xóa ca" cancel={() => setDeleting(undefined)}
      confirm={async () => { await care.deleteShift(deleting.id); if (selected === deleting.id) setSelected(""); refresh(); }}>
      <p>{nameFor(deleting.assigneeId)} · {formatDate(deleting.startsAt)}</p>
    </ConfirmationDialog>}
  </div>;
}

