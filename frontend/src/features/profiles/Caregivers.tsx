import { useState } from "react";
import type { FormEvent } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api } from "../../app/api/api";
import type { Caregiver } from "../../app/api/careTypes";
import { ConfirmationDialog, LoadError } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

export function Caregivers({ api, profileId, owner }: { api: Api; profileId: string; owner: boolean }) {
  const members = useResource((signal) => api.caregivers(profileId, signal), [api, profileId]);
  const [removing, setRemoving] = useState<Caregiver>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [feedback, setFeedback] = useState("");

  async function add(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || !owner) return;
    const form = event.currentTarget;
    const email = String(new FormData(form).get("email") ?? "").trim();
    setError("");
    setFeedback("");
    setBusy(true);
    try {
      const member = await api.addCaregiver(profileId, email);
      members.update((list) => [...(list ?? []).filter((item) => item.userId !== member.userId), member]);
      form.reset();
      setFeedback(`Đã chia sẻ hồ sơ với ${member.fullName}.`);
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) setError("Không tìm thấy tài khoản đã đăng ký với email này hoặc hồ sơ đã thay đổi.");
      else if (error instanceof ApiError && error.status === 409) setError("Tài khoản này đã được chia sẻ hồ sơ.");
      else setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  async function remove(member: Caregiver) {
    await api.removeCaregiver(profileId, member.userId);
    members.update((list) => (list ?? []).filter((item) => item.userId !== member.userId));
    setFeedback(`Đã thu hồi quyền của ${member.fullName}.`);
  }

  return <section className="panel management-panel" aria-label="Người thân được chia sẻ">
    <div className="panel-title"><h2>Người thân được chia sẻ</h2></div>
    {members.error && <LoadError message={members.error} retry={members.refresh} />}
    {!members.error && !members.data && <p className="field-note" role="status">Đang tải danh sách…</p>}
    {!members.error && members.data && <>
      <ul className="record-list">
        {members.data.map((member) => <li className="record management-record" key={member.userId}>
          <div><strong>{member.fullName}</strong><p>{member.email}</p><p>{member.role === "OWNER" ? "Chủ hồ sơ" : "Thành viên"}</p></div>
          {owner && member.role === "CAREGIVER" && <button className="button button-plain" disabled={busy}
            onClick={() => { setFeedback(""); setRemoving(member); }}>Thu hồi chia sẻ</button>}
        </li>)}
      </ul>
      {!members.data.some((member) => member.role === "CAREGIVER") && <p className="field-note">Chưa chia sẻ hồ sơ với thành viên nào.</p>}
      {owner && <form className="management-form" onSubmit={(event) => void add(event)}>
        <label>Email tài khoản đã đăng ký<input name="email" type="email" maxLength={254} required disabled={busy} /></label>
        <button type="submit" className="button" disabled={busy}>{busy ? "Đang chia sẻ…" : "Chia sẻ hồ sơ"}</button>
      </form>}
    </>}
    {error && <p className="inline-error" role="alert">{error}</p>}
    {feedback && <p className="success-text" role="status">{feedback}</p>}
    {owner && removing && <ConfirmationDialog title="Thu hồi quyền chia sẻ" action="Xác nhận thu hồi chia sẻ"
      cancel={() => setRemoving(undefined)} confirm={() => remove(removing)}>
      {removing.fullName} sẽ mất quyền truy cập hồ sơ và quyền xem các camera liên quan. Phiên xem đang mở của thành viên sẽ bị kết thúc.
    </ConfirmationDialog>}
  </section>;
}
