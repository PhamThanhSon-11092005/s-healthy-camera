import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api, Camera } from "../../app/api/api";
import type { CameraInput } from "../../app/api/careTypes";
import { CameraPanel } from "./CameraPanel";
import { CameraViewers } from "./CameraViewers";
import { Icon } from "../../shared/ui/DesignIcons";
import { ConfirmationDialog, EmptyState, PanelHeading } from "../../shared/ui/ManagementUi";

function cameraInput(form: FormData, withCredentials: boolean): CameraInput {
  const value = (key: string) => String(form.get(key) ?? "");
  const name = value("name").trim();
  const streamUrl = value("streamUrl").trim();
  if (!name) throw new Error("Nhập tên camera.");
  try {
    const url = new URL(streamUrl);
    const authority = /^rtsps?:\/\/([^/?#]*)/i.exec(streamUrl)?.[1];
    if (!authority || !url.hostname || authority.includes("@") || streamUrl.includes("#") || url.port === "0" || /\s/.test(streamUrl)) {
      throw new Error();
    }
  } catch {
    throw new Error("Nhập địa chỉ rtsp:// hoặc rtsps:// hợp lệ, tách tên đăng nhập và mật khẩu khỏi địa chỉ.");
  }

  const username = withCredentials ? value("username") : null;
  const password = withCredentials ? value("password") : null;
  if (withCredentials && (!username?.trim() || !password)) throw new Error("Nhập cả tên đăng nhập và mật khẩu của nguồn camera.");
  return { name, streamUrl, username, password, enabled: form.has("enabled") };
}

function CameraForm({ camera, save, cancel }: {
  camera?: Camera; save: (input: CameraInput) => Promise<void>; cancel: () => void;
}) {
  const [withCredentials, setWithCredentials] = useState(camera?.credentialsConfigured ?? false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    setError("");
    try {
      const data = cameraInput(new FormData(event.currentTarget), withCredentials);
      setBusy(true);
      await save(data);
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return <section className="panel management-panel" aria-label={camera ? "Sửa cấu hình camera" : "Thêm camera"}>
    <PanelHeading title={camera ? "Sửa cấu hình camera" : "Thêm camera"} />
    {camera && <p className="field-note">Nhập lại địa chỉ nguồn và thông tin đăng nhập nếu camera yêu cầu. Lưu cấu hình sẽ kết thúc phiên xem đang mở.</p>}
    <form className="management-form" autoComplete="off" onSubmit={(event) => void submit(event)}>
      <label>Tên camera<input name="name" defaultValue={camera?.name} maxLength={120} required autoFocus /></label>
      <label>Địa chỉ RTSP/RTSPS<input name="streamUrl" type="text" placeholder="rtsp://..." maxLength={2048}
        autoComplete="off" spellCheck={false} required /></label>
      <label className="checkbox-field"><input type="checkbox" checked={withCredentials} disabled={busy}
        onChange={(event) => setWithCredentials(event.target.checked)} /> Nguồn yêu cầu đăng nhập</label>
      {withCredentials && <div className="form-fields">
        <label>Tên đăng nhập camera<input name="username" maxLength={128} autoComplete="off" spellCheck={false} required /></label>
        <label>Mật khẩu camera<input name="password" type="password" maxLength={256} autoComplete="new-password" required /></label>
      </div>}
      {camera?.credentialsConfigured && !withCredentials && <p className="field-note">Lưu với tùy chọn này sẽ xóa thông tin đăng nhập nguồn đang lưu.</p>}
      <label className="checkbox-field"><input type="checkbox" name="enabled" defaultChecked={camera?.enabled ?? true} /> Bật camera</label>
      {error && <p className="inline-error" role="alert">{error}</p>}
      <div className="record-actions">
        <button type="submit" className="button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu camera"}</button>
        <button type="button" className="button button-secondary" disabled={busy} onClick={cancel}>Hủy</button>
      </div>
    </form>
  </section>;
}

export function CameraManagement({ api, token, accountId, camera, cameras, view, startRequest, playbackChanged,
  backToCameras, select, saved, removed }: {
  api: Api; token: string; accountId: string; camera?: Camera;
  view: "list" | "detail" | "hidden"; startRequest?: number;
  playbackChanged: (id: string, playing: boolean) => void;
  backToCameras: () => void;
  cameras: Camera[]; select: (id: string) => void; saved: (camera: Camera, editing: boolean) => void;
  removed: (camera: Camera, deleted: boolean) => void;
}) {
  const [draft, setDraft] = useState<"new" | Camera>();
  const [deleting, setDeleting] = useState<Camera>();
  const [closing, setClosing] = useState("");
  const list = view === "list";
  const detail = view === "detail" ? camera : undefined;
  const [openedList, setOpenedList] = useState(list);
  const adding = list && draft === "new";
  const editing = draft !== "new" && draft?.id === detail?.id ? draft : undefined;
  const shownDraft = adding ? "new" : editing;
  const showPreviews = list && !adding;
  // Keep each player mounted while browsing cameras, and release streams when leaving the camera section.
  const players = view === "hidden" ? [] : list || openedList ? cameras : camera ? [camera] : [];

  useEffect(() => {
    if (list) setOpenedList(true);
    setDraft(undefined);
    setDeleting(undefined);
  }, [list, view, detail?.id]);

  async function save(input: CameraInput) {
    const editing = draft && draft !== "new" ? draft : undefined;
    if (editing) setClosing(editing.id);
    try {
      const result = editing ? await api.withClosedStreams(editing.id, () => api.saveCamera(input, editing.id)) : await api.saveCamera(input);
      setDraft(undefined);
      saved(result, !!editing);
    } finally {
      setClosing("");
    }
  }

  async function remove(target: Camera) {
    setClosing(target.id);
    try {
      await api.withClosedStreams(target.id, () => api.deleteCamera(target.id));
      setDraft(undefined);
      removed(target, true);
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 404) throw error;
      removed(target, false);
    } finally {
      setClosing("");
    }
  }

  return <div className="panel-stack camera-management" hidden={view === "hidden" || (!list && !detail)}>
    {(detail || showPreviews) && <div className="management-toolbar camera-toolbar">
      {detail && <button className="outline-button" disabled={!!closing} onClick={backToCameras}>
        <span aria-hidden="true">←</span> Quay lại danh sách camera
      </button>}
      {showPreviews && <button className="primary-button" onClick={() => setDraft("new")}><Icon name="plus" size={16} /> Thêm camera</button>}
      {detail?.ownerAccountId === accountId && !shownDraft && <div className="record-actions">
        <button className="outline-button" disabled={!!closing} onClick={() => setDraft(detail)}>Sửa cấu hình</button>
        <button className="button button-plain" disabled={!!closing} onClick={() => setDeleting(detail)}>Xóa camera</button>
      </div>}
    </div>}
    {shownDraft && <CameraForm key={shownDraft === "new" ? "new" : shownDraft.id} camera={shownDraft === "new" ? undefined : shownDraft}
      save={save} cancel={() => setDraft(undefined)} />}
    <ul className={list ? "camera-list camera-list-grid" : "camera-list"} aria-label={list ? "Danh sách camera" : undefined}
      hidden={!players.length || (!showPreviews && !detail)}>
      {players.map((item) => {
        const expanded = item.id === detail?.id;
        const owner = item.ownerAccountId === accountId;
        const selected = item.id === camera?.id;
        return <li key={item.id} className={expanded ? "panel-stack" : "camera-preview"} hidden={!showPreviews && !expanded}>
          {closing === item.id ? <p className="field-note" role="status">Đang đóng phiên xem camera…</p> :
            <CameraPanel key={item.updatedAt} api={api} token={token} camera={item} owner={owner}
              compact={!expanded} autoPreview={showPreviews && (!selected || startRequest !== undefined)}
              startRequest={selected ? startRequest : undefined}
              openCamera={() => select(item.id)} playbackChanged={playbackChanged}>
              {expanded && owner && !shownDraft && <CameraViewers api={api} camera={item} />}
            </CameraPanel>}
        </li>;
      })}
    </ul>
    {showPreviews && cameras.length === 0 && <section className="panel">
      <EmptyState icon="camera" title="Chưa có camera gia đình">Thêm camera hoặc nhờ chủ camera cấp quyền xem cho bạn.</EmptyState>
    </section>}
    {detail && deleting?.id === detail.id && <ConfirmationDialog title="Xóa camera" action="Xác nhận xóa camera"
      cancel={() => setDeleting(undefined)} confirm={() => remove(deleting)}>
      Camera {deleting.name}, cấu hình nguồn và các quyền xem đã cấp sẽ bị xóa. Phiên xem trong tab này sẽ được đóng trước.
    </ConfirmationDialog>}
  </div>;
}
