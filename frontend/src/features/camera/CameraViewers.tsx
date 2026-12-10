import { useState } from "react";
import type { FormEvent } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api, Camera, CameraViewer } from "../../app/api/api";
import { ConfirmationDialog, LoadError } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

export function CameraViewers({ api, camera }: { api: Api; camera: Camera }) {
  const viewers = useResource((signal) => api.viewers(camera.id, signal), [api, camera.id], 15_000);
  const [email, setEmail] = useState("");
  const [revoking, setRevoking] = useState<CameraViewer>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");

  async function grant(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !email.trim()) return;
    setError("");
    setFeedback("");
    setBusy(true);
    try {
      await api.grantViewer(camera.id, email.trim());
      setEmail("");
      viewers.refresh();
      setFeedback("Đã cấp quyền xem camera.");
    } catch (error) {
      setError(error instanceof ApiError && error.status === 404
        ? "Không tìm thấy tài khoản đủ điều kiện với email này." : errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function revoke(viewer: CameraViewer) {
    await api.revokeViewer(camera.id, viewer.userId);
    viewers.update((items) => (items ?? []).filter((item) => item.userId !== viewer.userId));
    setFeedback(`Đã thu hồi quyền xem camera của ${viewer.fullName}.`);
  }

  return <section className="panel management-panel" aria-label="Quyền xem camera">
    <div className="panel-title"><h2>Quyền xem camera</h2></div>
    {viewers.error && <LoadError message={viewers.error} retry={viewers.refresh} />}
    {!viewers.error && !viewers.data && <p className="field-note" role="status">Đang tải người xem…</p>}
    {viewers.data?.length === 0 && <p className="field-note">Chưa cấp quyền xem camera này.</p>}
    {!!viewers.data?.length && <ul className="record-list">
      {viewers.data.map((viewer) => <li className="record management-record" key={viewer.userId}>
        <div><strong>{viewer.fullName}</strong><p>{viewer.email}</p></div>
        <button className="button button-plain" onClick={() => { setError(""); setFeedback(""); setRevoking(viewer); }}>
          Thu hồi quyền xem
        </button>
      </li>)}
    </ul>}
    <form className="management-form" onSubmit={(event) => void grant(event)}>
      <label>Email tài khoản đã đăng ký<input type="email" value={email} onChange={(event) => setEmail(event.target.value)}
        maxLength={254} required disabled={busy} /></label>
      <div className="record-actions"><button type="submit" className="outline-button" disabled={busy}>
        {busy ? "Đang cấp quyền…" : "Cấp quyền xem"}
      </button></div>
    </form>
    {error && <p className="inline-error" role="alert">{error}</p>}
    {feedback && <p className="success-text" role="status">{feedback}</p>}
    {revoking && <ConfirmationDialog title="Thu hồi quyền xem camera" action="Xác nhận thu hồi quyền xem"
      cancel={() => setRevoking(undefined)} confirm={() => revoke(revoking)}>
      Phiên đang mở của {revoking.fullName} sẽ kết thúc.
    </ConfirmationDialog>}
  </section>;
}
