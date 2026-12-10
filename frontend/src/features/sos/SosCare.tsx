import { useRef, useState } from "react";
import type { Api, Profile } from "../../app/api/api";
import { errorMessage } from "../../app/api/api";
import type { ProfileCareApi } from "../../app/api/profileCareApi";
import { CareContent, CareForm, CarePanel, fieldText } from "../../shared/ui/CareUi";
import { PageControls } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";

export function SosCare({ care, api, profile, initialId }: { care: ProfileCareApi; api: Api; profile: Profile; initialId?: string }) {
  const [selected, setSelected] = useState(initialId ?? "");
  const [page, setPage] = useState(0);
  const [opened, setOpened] = useState(false);
  const [feedback, setFeedback] = useState("");
  const [accepting, setAccepting] = useState(false);
  const [error, setError] = useState("");
  const submission = useRef<{ message: string; id: string }>(null);
  const list = useResource((signal) => care.sos(signal, page), [care, page], 10_000);
  const detail = useResource((signal) => selected ? care.getSos(selected, signal) : Promise.resolve(null), [care, selected], 10_000);
  const members = useResource((signal) => api.caregivers(profile.id, signal), [api, profile.id]);
  const name = (id: string) => members.data?.find((user) => user.userId === id)?.fullName ?? "Thành viên chăm sóc";

  async function send(data: FormData) {
    const message = fieldText(data, "message");
    if (!message) throw new Error("Nhập nội dung cần hỗ trợ.");
    if (submission.current?.message !== message) submission.current = { message, id: crypto.randomUUID() };
    const response = await care.sendSos(message, submission.current.id);
    submission.current = null;
    setSelected(response.id); setOpened(false); setPage(0); list.refresh();
    setFeedback("Đã gửi SOS cho hồ sơ " + profile.fullName + ".");
  }

  async function accept() {
    setAccepting(true); setError("");
    try {
      const response = await care.acceptSos(selected);
      detail.update(() => response); list.refresh();
    } catch (cause) {
      setError(errorMessage(cause)); detail.refresh();
    } finally {
      setAccepting(false);
    }
  }

  return <div className="panel-stack">
    <CarePanel title={"SOS · " + profile.fullName} action={<button className="primary-button" onClick={() => setOpened(true)}>Gửi SOS</button>}>
      {feedback && <p role="status">{feedback}</p>}
      {opened && <CareForm title={"Yêu cầu hỗ trợ cho " + profile.fullName} fields={[
        { name: "message", label: "Nội dung cần hỗ trợ", type: "textarea", required: true, max: 1000 },
      ]} submitLabel="Xác nhận gửi SOS" save={send} close={() => setOpened(false)} />}
      <CareContent resource={list}>{(data) => <>
        {!data.items.length && <p>Chưa có yêu cầu SOS.</p>}
        <ul className="care-records">{data.items.map((row) => <li key={row.id}>
          <strong>{row.status === "OPEN" ? "Chờ tiếp nhận" : "Đã tiếp nhận"} · {formatDate(row.createdAt)}</strong>
          <p>{row.message}</p><button className="outline-button" onClick={() => { setSelected(row.id); setError(""); }}>Xem chi tiết SOS</button>
        </li>)}</ul>
        <PageControls page={page} total={data.totalPages} select={setPage} />
      </>}</CareContent>
    </CarePanel>
    {selected && <CarePanel title="Chi tiết SOS"><CareContent resource={detail}>{(row) => row && <>
      <p>{row.message}</p><p>Người gửi {name(row.requestedBy)} · {formatDate(row.createdAt)}</p>
      {row.acknowledgedBy && row.acknowledgedAt ? <p>Đã tiếp nhận bởi {name(row.acknowledgedBy)} · {formatDate(row.acknowledgedAt)}</p>
        : <button className="primary-button" onClick={() => void accept()} disabled={accepting}>Tiếp nhận SOS</button>}
      {error && <p className="inline-error" role="alert">{error}</p>}
    </>}</CareContent></CarePanel>}
  </div>;
}

