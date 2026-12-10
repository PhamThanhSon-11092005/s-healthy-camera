import { useState } from "react";
import type { FormEvent } from "react";
import { errorMessage } from "../../app/api/api";
import type { Api, Profile } from "../../app/api/api";
import { FaceCapture } from "./FaceCapture";
import { ConfirmationDialog, LoadError } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

export function FaceEnrollment({ api, profile }: { api: Api; profile: Profile }) {
  const templates = useResource(api.faceTemplates, [api]);
  const settings = useResource((signal) => api.faceSettings(profile.id, signal), [api, profile.id]);
  const [busy, setBusy] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [scanning, setScanning] = useState(false);
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");
  const enrolled = templates.data?.includes(profile.id);

  async function save(read: () => Promise<number[][]>) {
    if (busy) return false;
    setError("");
    setFeedback("");
    if (!consent) {
      setError("Hãy xác nhận người thân đã đồng ý nhận diện.");
      return false;
    }
    setBusy(true);
    try {
      await api.saveFaceTemplate(profile.id, await read());
      templates.refresh();
      settings.refresh();
      setScanning(false);
      setConsent(false);
      setFeedback(`Đã lưu mẫu cho ${profile.fullName}.`);
      return true;
    } catch (error) {
      setError(errorMessage(error));
      return false;
    } finally {
      setBusy(false);
    }
  }

  async function upload(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const files = new FormData(form).getAll("photos").filter((entry): entry is File => entry instanceof File && entry.size > 0);
    if (files.length < 1 || files.length > 3) {
      setError("Chọn từ 1 đến 3 ảnh cho mỗi người.");
      return;
    }
    if (await save(async () => (await import("./faceModel")).readFacePhotos(files))) form.reset();
  }

  async function toggle() {
    if (busy || !settings.data) return;
    setBusy(true);
    setError("");
    try {
      const updated = await api.setFaceEnabled(profile.id, !settings.data.enabled);
      settings.update(() => updated);
      setFeedback(updated.enabled ? "Đã bật nhận diện." : "Đã tạm dừng nhận diện.");
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    await api.deleteFaceTemplate(profile.id);
    templates.update((items) => (items ?? []).filter((id) => id !== profile.id));
    setFeedback(`Đã xóa mẫu của ${profile.fullName}.`);
  }

  return <section className="panel management-panel" aria-labelledby="face-enrollment-heading">
    <div className="panel-title">
      <h2 id="face-enrollment-heading">Đăng ký nhận diện người thân</h2>
      {enrolled !== undefined && <span className={enrolled && settings.data?.enabled ? "pill pill-good" : "pill"}>
        {enrolled ? (settings.data?.enabled === false ? "Đang tắt nhận diện" : "Đã đăng ký") : "Chưa đăng ký"}</span>}
    </div>
    <p className="field-note">Quét bằng camera của thiết bị đang mở trang này. Ảnh được xử lý trên thiết bị và hệ thống lưu mẫu nhận diện đã mã hóa cho {profile.fullName}.</p>
    {templates.error && <LoadError message={templates.error} retry={templates.refresh} />}
    {settings.error && <LoadError message={settings.error} retry={settings.refresh} />}
    <label className="checkbox-field"><input type="checkbox" checked={consent} disabled={busy}
      onChange={event => {
        setConsent(event.target.checked);
        setError("");
        if (!event.target.checked) setScanning(false);
      }} />
      Người thân đã đồng ý đăng ký nhận diện</label>
    {scanning ? <FaceCapture busy={busy} cancel={() => { setScanning(false); setError(""); }}
      save={descriptors => save(async () => descriptors)} /> : <>
      <div className="record-actions">
        <button className="primary-button" type="button" disabled={busy || !consent} onClick={() => {
          setError(""); setFeedback(""); setScanning(true);
        }}>{enrolled ? "Quét lại khuôn mặt" : "Bắt đầu quét"}</button>
        {enrolled && settings.data && <button className="button button-secondary" type="button" disabled={busy}
          onClick={() => void toggle()}>{settings.data.enabled ? "Tạm dừng nhận diện" : "Bật nhận diện"}</button>}
        {enrolled && <button className="button button-plain" type="button" disabled={busy} onClick={() => {
          setError("");
          setFeedback("");
          setRemoving(true);
        }}>Xóa mẫu</button>}
      </div>
      <details className="face-upload">
        <summary>Tải ảnh lên</summary>
        <form className="management-form" onSubmit={(event) => void upload(event)}>
          <label>Ảnh khuôn mặt
            <input name="photos" type="file" accept="image/jpeg,image/png,image/webp" multiple required disabled={busy} />
          </label>
          <p className="field-note">Chọn 1–3 ảnh JPG, PNG hoặc WebP, tối đa 20 MB mỗi ảnh.</p>
          <button className="outline-button" type="submit" disabled={busy || !consent}>{busy ? "Đang xử lý ảnh…" : "Lưu mẫu từ ảnh"}</button>
        </form>
      </details>
    </>}
    {error && <p className="inline-error" role="alert">{error}</p>}
    {feedback && <p className="success-text" role="status">{feedback}</p>}
    {removing && <ConfirmationDialog title="Xóa mẫu nhận diện" action="Xác nhận xóa"
      cancel={() => setRemoving(false)} confirm={remove}>
      Mẫu nhận diện của {profile.fullName} sẽ bị xóa khỏi gia đình.
    </ConfirmationDialog>}
  </section>;
}
