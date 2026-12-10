import { useState } from "react";
import type { FormEvent } from "react";
import { errorMessage } from "../../app/api/api";
import type { Api } from "../../app/api/api";
import type { AddressInput } from "../../app/api/careTypes";
import { ConfirmationDialog, LoadError } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

function readAddress(form: FormData): AddressInput {
  const value = (field: string) => String(form.get(field) ?? "").trim();
  const addressLine = value("addressLine");
  const ward = value("ward");
  const province = value("province");
  const countryCode = value("countryCode").toUpperCase();
  if (!addressLine || !ward || !province || !/^[A-Z]{2}$/.test(countryCode)) {
    throw new Error("Nhập địa chỉ, phường/xã, tỉnh/thành phố và mã quốc gia gồm hai chữ cái.");
  }

  const latitude = value("latitude") === "" ? null : Number(value("latitude"));
  const longitude = value("longitude") === "" ? null : Number(value("longitude"));
  if ((latitude === null) !== (longitude === null)) throw new Error("Nhập cả vĩ độ và kinh độ hoặc để trống cả hai.");
  if ((latitude !== null && (!Number.isFinite(latitude) || Math.abs(latitude) > 90)) ||
    (longitude !== null && (!Number.isFinite(longitude) || Math.abs(longitude) > 180))) {
    throw new Error("Vĩ độ phải từ -90 đến 90 và kinh độ từ -180 đến 180.");
  }
  return { addressLine, ward, province, countryCode, latitude, longitude };
}

export function ProfileAddress({ api, profileId, owner }: { api: Api; profileId: string; owner: boolean }) {
  const address = useResource((signal) => api.address(profileId, signal), [api, profileId]);
  const [editing, setEditing] = useState(false);
  const [removing, setRemoving] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !owner) return;
    setError("");
    setFeedback("");
    try {
      const body = readAddress(new FormData(event.currentTarget));
      setBusy(true);
      const saved = await api.saveAddress(profileId, body);
      address.update(() => saved);
      setEditing(false);
      setFeedback("Đã lưu địa chỉ giám sát.");
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function remove() {
    await api.deleteAddress(profileId);
    address.update(() => null);
    setFeedback("Đã xóa địa chỉ giám sát.");
  }

  const current = address.error ? undefined : address.data;
  return <section className="panel management-panel" aria-label="Địa chỉ giám sát">
    <div className="panel-title">
      <h2>Địa chỉ giám sát</h2>
      {owner && current !== undefined && !editing && <div className="record-actions">
        <button className="outline-button" onClick={() => { setEditing(true); setError(""); setFeedback(""); }}>
          {current ? "Sửa địa chỉ" : "Thêm địa chỉ"}
        </button>
        {current && <button className="button button-plain" onClick={() => { setFeedback(""); setRemoving(true); }}>Xóa địa chỉ</button>}
      </div>}
    </div>
    {address.error && <LoadError message={address.error} retry={address.refresh} />}
    {!address.error && current === undefined && <p className="field-note" role="status">Đang tải địa chỉ…</p>}
    {current === null && !editing && <p className="field-note">Hồ sơ chưa có địa chỉ giám sát.</p>}
    {current && !editing && <dl className="profile-details">
      <div className="profile-notes"><dt>Địa chỉ</dt><dd>{current.addressLine}</dd></div>
      <div><dt>Phường/xã</dt><dd>{current.ward}</dd></div>
      <div><dt>Tỉnh/thành phố</dt><dd>{current.province}</dd></div>
      <div><dt>Mã quốc gia</dt><dd>{current.countryCode}</dd></div>
      {current.latitude !== null && current.longitude !== null && <div><dt>Vĩ độ, kinh độ</dt><dd>{current.latitude}, {current.longitude}</dd></div>}
    </dl>}
    {owner && editing && current !== undefined && <form className="management-form" aria-label="Biểu mẫu địa chỉ" onSubmit={(event) => void save(event)}>
      <div className="form-fields">
        <label className="profile-notes">Địa chỉ<input name="addressLine" defaultValue={current?.addressLine} maxLength={300} required autoFocus /></label>
        <label>Phường/xã<input name="ward" defaultValue={current?.ward} maxLength={120} required /></label>
        <label>Tỉnh/thành phố<input name="province" defaultValue={current?.province} maxLength={120} required /></label>
        <label>Mã quốc gia<input name="countryCode" defaultValue={current?.countryCode ?? "VN"} pattern="[A-Za-z]{2}" maxLength={2} required /></label>
        <div className="form-fields profile-notes">
          <label>Vĩ độ (tùy chọn)<input name="latitude" type="number" step="any" min={-90} max={90} defaultValue={current?.latitude ?? ""} /></label>
          <label>Kinh độ (tùy chọn)<input name="longitude" type="number" step="any" min={-180} max={180} defaultValue={current?.longitude ?? ""} /></label>
        </div>
      </div>
      <p className="field-note">Nhập cả hai tọa độ hoặc để trống cả hai ô.</p>
      {error && <p className="inline-error" role="alert">{error}</p>}
      <div className="record-actions">
        <button type="submit" className="button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu địa chỉ"}</button>
        <button type="button" className="button button-secondary" disabled={busy} onClick={() => setEditing(false)}>Hủy</button>
      </div>
    </form>}
    {feedback && <p className="success-text" role="status">{feedback}</p>}
    {owner && removing && <ConfirmationDialog title="Xóa địa chỉ giám sát" action="Xác nhận xóa địa chỉ"
      cancel={() => setRemoving(false)} confirm={remove}>Địa chỉ giám sát của hồ sơ này sẽ bị xóa.</ConfirmationDialog>}
  </section>;
}
