import { useLayoutEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { errorMessage } from "../../app/api/api";
import type { Api, Contact, ContactInput, Profile } from "../../app/api/api";
import { Icon } from "../../shared/ui/DesignIcons";
import { EmptyState, LoadError, PanelHeading } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

const initial: ContactInput = { fullName: "", phone: "", relationship: "", priority: 1, voiceConsent: false, cameraFallback: false };

export function Contacts({ api, profile, owner }: { api: Api; profile: Profile; owner: boolean }) {
  const profileId = profile.id;
  const contacts = useResource((signal) => api.contacts(profileId, signal), [api, profileId]);
  const [editing, setEditing] = useState<Contact | "new">();
  const [removing, setRemoving] = useState<Contact>();
  const [form, setForm] = useState(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const formTrigger = useRef<HTMLButtonElement>(null);

  useLayoutEffect(() => {
    if (editing || busy || !formTrigger.current) return;
    const trigger = formTrigger.current;
    formTrigger.current = null;
    trigger.focus();
  }, [editing, busy]);

  function openForm(contact: Contact | "new", trigger: HTMLButtonElement) {
    formTrigger.current = trigger;
    setRemoving(undefined);
    setEditing(contact);
    setForm(contact === "new" ? initial : {
      fullName: contact.fullName,
      phone: contact.phone,
      relationship: contact.relationship,
      priority: contact.priority,
      voiceConsent: contact.voiceConsent,
      cameraFallback: contact.cameraFallback,
    });
    setMessage("");
    setError("");
  }

  function closeForm() {
    setEditing(undefined);
    setError("");
  }

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!editing || busy) return;
    const input = { ...form,
      fullName: form.fullName.trim(),
      phone: form.phone.trim(),
      relationship: form.relationship.trim(),
      priority: form.priority,
    };
    if (!input.fullName || !input.relationship || !/^\+?[0-9][0-9 .()\-]{6,24}$/.test(input.phone)) {
      setError("Nhập họ tên, quan hệ và số điện thoại hợp lệ.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      await api.saveContact(profileId, input, editing === "new" ? undefined : editing.id);
      contacts.refresh();
      closeForm();
      setMessage(editing === "new" ? "Đã thêm liên hệ." : "Đã cập nhật liên hệ.");
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function remove(contact: Contact) {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await api.deleteContact(profileId, contact.id);
      contacts.refresh();
      setRemoving(undefined);
      setMessage("Đã xóa liên hệ.");
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="panel contacts-panel">
      <PanelHeading title="Danh sách liên hệ" action={owner && <button className="primary-button" disabled={!!editing || !!removing}
        onClick={(event) => openForm("new", event.currentTarget)}><Icon name="plus" size={16} /> Thêm liên hệ</button>} />
      <p className="field-note">Hồ sơ đang xem <strong>{profile.fullName}</strong></p>
      {!owner && <p className="field-note">Chủ hồ sơ có quyền cập nhật danh sách này.</p>}
      {editing && (
        <form key={editing === "new" ? "new" : editing.id} className="contact-form" onSubmit={(event) => void save(event)}>
          <h3>{editing === "new" ? "Thêm liên hệ" : "Sửa liên hệ"}</h3>
          <div className="form-fields">
            <label>Họ và tên<input name="fullName" autoFocus required maxLength={120} value={form.fullName} onChange={(event) => setForm({ ...form, fullName: event.target.value })} /></label>
            <label>Số điện thoại<input name="phone" type="tel" required maxLength={26} value={form.phone} onChange={(event) => setForm({ ...form, phone: event.target.value, voiceConsent: false, cameraFallback: false })} /></label>
            <label>Quan hệ<input name="relationship" required maxLength={80} value={form.relationship} onChange={(event) => setForm({ ...form, relationship: event.target.value })} /></label>
            <label>Thứ tự ưu tiên<input name="priority" type="number" min={1} max={100} step={1} required aria-describedby="contact-priority-help"
              value={Number.isNaN(form.priority) ? "" : form.priority} onChange={(event) => setForm({ ...form, priority: event.target.valueAsNumber })} /></label>
          </div>
          <p id="contact-priority-help" className="field-note">Số nhỏ hơn được gọi trước.</p>
          <label className="checkbox-field"><input type="checkbox" checked={form.voiceConsent} onChange={(event) =>
            setForm({ ...form, voiceConsent: event.target.checked, cameraFallback: event.target.checked && form.cameraFallback })} />
            Người này đã đồng ý nhận cuộc gọi tự động</label>
          <label className="checkbox-field"><input type="checkbox" checked={form.cameraFallback} disabled={!form.voiceConsent}
            onChange={(event) => setForm({ ...form, cameraFallback: event.target.checked })} />
            Dùng dự phòng khi camera chưa xác định được người</label>
          {error && <p className="inline-error" role="alert">{error}</p>}
          <div className="record-actions">
            <button type="submit" className="button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu liên hệ"}</button>
            <button type="button" className="button button-secondary" disabled={busy} onClick={closeForm}>Hủy</button>
          </div>
        </form>
      )}
      {message && <p className="success-text" role="status">{message}</p>}
      {contacts.error && <LoadError title="Không tải được liên hệ" message={contacts.error} retry={contacts.refresh} />}
      {!contacts.error && !contacts.data && <p className="field-note" role="status">Đang tải liên hệ…</p>}
      {!contacts.error && contacts.data?.length === 0 && !editing && <EmptyState icon="help" title="Chưa có liên hệ khẩn cấp">
        {owner ? "Thêm người có thể hỗ trợ khi có cảnh báo." : "Chủ hồ sơ có thể thêm người hỗ trợ."}
      </EmptyState>}
      {contacts.data && contacts.data.length > 0 && (
        <ul className="record-list">
          {contacts.data.map((contact) => (
            <li className="record contact-record" key={contact.id}>
              <div>
                <strong>{contact.fullName}</strong>
                <p>{contact.relationship} · Ưu tiên {contact.priority}</p>
                <p>{contact.voiceConsent ? "Đã đồng ý nhận cuộc gọi tự động" : "Chưa đồng ý nhận cuộc gọi tự động"}
                  {contact.cameraFallback && " · Dự phòng khi chưa xác định người"}</p>
              </div>
              <span className="phone">{contact.phone}</span>
              {owner && <div className="record-actions">
                <button className="outline-button" aria-label={"Sửa " + contact.fullName} disabled={busy}
                  onClick={(event) => openForm(contact, event.currentTarget)}>Sửa</button>
                <button className="button button-plain" aria-label={"Xóa " + contact.fullName} disabled={busy} onClick={() => {
                  formTrigger.current = null;
                  setEditing(undefined);
                  setRemoving(contact);
                  setMessage("");
                  setError("");
                }}>Xóa</button>
              </div>}
            </li>
          ))}
        </ul>
      )}
      {removing && (
        <section className="notice" aria-label="Xác nhận xóa liên hệ">
          <p>Xóa liên hệ <strong>{removing.fullName}</strong> khỏi hồ sơ này?</p>
          {error && <p className="inline-error" role="alert">{error}</p>}
          <div className="record-actions">
            <button className="button button-danger" disabled={busy} onClick={() => void remove(removing)}>Xác nhận xóa</button>
            <button className="button button-secondary" disabled={busy} onClick={() => { setRemoving(undefined); setError(""); }}>Hủy</button>
          </div>
        </section>
      )}
    </section>
  );
}
