import { careLabels } from "../../app/careNavigation";
import type { CareArea } from "../../app/careNavigation";
import { useState } from "react";
import type { FormEvent } from "react";
import { errorMessage } from "../../app/api/api";
import type { Api, Profile, ProfileInput } from "../../app/api/api";
import { Caregivers } from "./Caregivers";
import { FaceEnrollment } from "../recognition/FaceEnrollment";
import { ConfirmationDialog, LoadError, PanelHeading } from "../../shared/ui/ManagementUi";
import { ProfileAddress } from "./ProfileAddress";
import { formatDate, useResource } from "../../shared/ui/ui";

const ageGroups: Record<ProfileInput["ageGroup"], string> = {
  ELDERLY: "Người cao tuổi", CHILD: "Trẻ em", ADULT: "Người trưởng thành",
};
const genders: Record<ProfileInput["gender"], string> = {
  MALE: "Nam", FEMALE: "Nữ", OTHER: "Khác", UNSPECIFIED: "Chưa xác định",
};

export function ProfileList({ profiles, selectedId, accountId, select }: {
  profiles: Profile[]; selectedId?: string; accountId: string; select: (id: string) => void;
}) {
  return (
    <ul className="record-list">
      {profiles.map((profile) => (
        <li key={profile.id}>
          <button className="profile-row" aria-pressed={profile.id === selectedId} onClick={() => select(profile.id)}>
            <span className="profile-initial" aria-hidden="true">{Array.from(profile.fullName)[0]?.toLocaleUpperCase("vi-VN")}</span>
            <span><strong>{profile.fullName}</strong><small>{profile.ownerAccountId === accountId ? "Chủ hồ sơ" : "Được chia sẻ"}</small></span>
          </button>
        </li>
      ))}
    </ul>
  );
}

export function ProfileDetails({ api, profile, owner, edit, remove, openCare, showShifts }: {
  api: Api; profile: Profile; owner: boolean; edit: () => void; remove: () => Promise<void>;
  openCare: (area: CareArea) => void; showShifts: boolean;
}) {
  const detail = useResource((signal) => api.profile(profile.id, signal), [api, profile.id, profile.updatedAt]);
  const [deleting, setDeleting] = useState(false);
  const current = detail.error ? undefined : detail.data;

  return <div className="panel-stack">
    <section className="panel management-panel" aria-label="Chi tiết hồ sơ">
      <PanelHeading title={current?.fullName ?? "Chi tiết hồ sơ"}
        action={current && <span className="pill">{owner ? "Chủ hồ sơ" : "Được chia sẻ"}</span>} />
      {detail.error && <LoadError message={detail.error} retry={detail.refresh} />}
      {!detail.error && !current && <p className="field-note" role="status">Đang tải chi tiết…</p>}
      {current && <>
        <dl className="profile-details">
          <div><dt>Ngày sinh</dt><dd>{formatDate(current.dateOfBirth, true)}</dd></div>
          <div><dt>Nhóm tuổi</dt><dd>{ageGroups[current.ageGroup]}</dd></div>
          <div><dt>Giới tính</dt><dd>{genders[current.gender]}</dd></div>
          {current.medicalNotes && <div className="profile-notes"><dt>Ghi chú sức khỏe</dt><dd>{current.medicalNotes}</dd></div>}
        </dl>
        <div className="record-actions profile-edit">
          {owner && <button className="outline-button" onClick={edit}>Sửa hồ sơ</button>}
          <button className="outline-button" onClick={() => openCare("incidents")}>Xem sự cố</button>
          {owner && <button className="button button-plain" onClick={() => setDeleting(true)}>Xóa hồ sơ</button>}
        </div>
      </>}
    </section>
    {current && <>
      <section className="panel management-panel" aria-label="Chăm sóc người thân">
        <PanelHeading title="Chăm sóc người thân" />
        <nav className="care-navigation" aria-label="Chức năng chăm sóc">
          {(["sos", "diary", "medical", "measurements", "medications", "appointments", "shifts"] as const)
            .filter((area) => area !== "shifts" || showShifts).map((area) =>
              <button className={area === "sos" ? "primary-button" : "outline-button"} key={area}
                onClick={() => openCare(area)}>{careLabels[area]}</button>)}
        </nav>
      </section>
      {owner && <FaceEnrollment key={current.id} api={api} profile={current} />}
      <ProfileAddress api={api} profileId={profile.id} owner={owner} />
      <Caregivers api={api} profileId={profile.id} owner={owner} />
    </>}
    {owner && deleting && <ConfirmationDialog title="Xóa hồ sơ người thân" action="Xác nhận xóa hồ sơ"
      cancel={() => setDeleting(false)} confirm={remove}>
      Hồ sơ {profile.fullName} cùng địa chỉ, liên hệ, quyền chia sẻ, mẫu nhận diện và dữ liệu chăm sóc liên quan sẽ bị xóa.
    </ConfirmationDialog>}
  </div>;
}

export function ProfileForm({ api, profile, cancel, onSave }: {
  api: Api; profile?: Profile; cancel: () => void; onSave: (profile: Profile) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) return;
    const fields = new FormData(event.currentTarget);
    const input: ProfileInput = {
      fullName: String(fields.get("fullName")).trim(),
      dateOfBirth: String(fields.get("dateOfBirth")),
      ageGroup: fields.get("ageGroup") as ProfileInput["ageGroup"],
      gender: fields.get("gender") as ProfileInput["gender"],
      medicalNotes: String(fields.get("medicalNotes")).trim() || null,
    };
    if (!input.fullName) {
      setError("Nhập họ tên người thân.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      onSave(await api.saveProfile(input, profile?.id));
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="panel profile-form" aria-label={profile ? "Sửa hồ sơ" : "Thêm hồ sơ"} onSubmit={(event) => void submit(event)}>
      <h2>{profile ? "Sửa hồ sơ" : "Thêm hồ sơ người thân"}</h2>
      <div className="form-fields">
        <label>Họ và tên<input name="fullName" defaultValue={profile?.fullName} maxLength={120} autoFocus required /></label>
        <label>Ngày sinh<input name="dateOfBirth" type="date" defaultValue={profile?.dateOfBirth} max={new Intl.DateTimeFormat("sv-SE").format(new Date())} required /></label>
        <label>Nhóm tuổi<select name="ageGroup" defaultValue={profile?.ageGroup ?? "ELDERLY"}>
          {Object.entries(ageGroups).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <label>Giới tính<select name="gender" defaultValue={profile?.gender ?? "UNSPECIFIED"}>
          {Object.entries(genders).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select></label>
        <label className="profile-notes">Ghi chú sức khỏe<textarea name="medicalNotes" defaultValue={profile?.medicalNotes ?? ""} maxLength={2000} rows={3} /></label>
      </div>
      {error && <p className="inline-error" role="alert">{error}</p>}
      <div className="record-actions">
        <button type="submit" className="primary-button" disabled={busy}>{busy ? "Đang lưu…" : "Lưu hồ sơ"}</button>
        <button type="button" className="outline-button" disabled={busy} onClick={cancel}>Hủy</button>
      </div>
    </form>
  );
}
