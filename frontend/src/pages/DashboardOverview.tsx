import type { Api, Camera, Profile } from "../app/api/api";
import { Icon } from "../shared/ui/DesignIcons";
import type { IconName } from "../shared/ui/DesignIcons";
import { ProfileList } from "../features/profiles/Profiles";
import { formatDate, useResource } from "../shared/ui/ui";
import { EmptyState, LoadError, PanelHeading } from "../shared/ui/ManagementUi";

function StatCard({ icon, label, value, detail, onClick }: {
  icon: IconName; label: string; value?: number | string; detail: string; onClick: () => void;
}) {
  return <button className="stat-card" onClick={onClick}>
    <span className="stat-head"><span className="feature-icon"><Icon name={icon} /></span><span>{label}</span><Icon name="arrow" size={16} /></span>
    <strong className="stat-value">{value ?? "—"}</strong>
    <span className="stat-foot">{detail}</span>
  </button>;
}

export function DashboardOverview({ api, profile, profiles, profileError, camera, cameras, cameraError, accountId,
  addProfile, openProfiles, openCameraList, openCamera, openAlerts, openContacts, openAccount }: {
  api: Api; profile?: Profile; profiles?: Profile[]; profileError: string; camera?: Camera; cameras?: Camera[];
  cameraError: string; accountId: string; addProfile: () => void; openProfiles: (id?: string) => void;
  openCameraList: () => void; openCamera: (id: string) => void; openAlerts: () => void; openContacts: () => void; openAccount: () => void;
}) {
  const contacts = useResource((signal) => profile ? api.contacts(profile.id, signal) : Promise.resolve([]), [api, profile?.id]);
  const alerts = useResource((signal) => api.aiAlerts(0, signal), [api], 10_000);
  const contactCount = profile && !contacts.error ? contacts.data?.length : undefined;
  const contactDetail = contacts.error ? "Chưa tải được liên hệ" : profile?.fullName ?? "Theo hồ sơ người thân";
  const alertCount = alerts.error ? undefined : alerts.data?.length;
  const cameraStatus = camera?.enabled ? "Đã bật" : "Đã tắt";

  return <>
    <div className="section-title-row">
      <h2>Tình hình chăm sóc</h2>
      <button className="primary-button" onClick={addProfile}><Icon name="plus" size={16} /> Thêm hồ sơ</button>
    </div>
    <div className="stat-grid" aria-label="Tóm tắt chăm sóc">
      <StatCard icon="users" label="Người thân" value={profiles?.length} detail={profileError ? "Chưa tải được hồ sơ" : "Hồ sơ có thể xem"} onClick={() => openProfiles()} />
      <StatCard icon="camera" label="Camera" value={cameraError ? undefined : cameras?.length} detail={cameraError ? "Chưa tải được camera" : "Camera có thể xem"} onClick={openCameraList} />
      <StatCard icon="bell" label="Cảnh báo AI" value={alertCount === 30 ? "30+" : alertCount} detail={alerts.error ? "Chưa tải được cảnh báo" : "Cảnh báo gần đây"} onClick={openAlerts} />
      <StatCard icon="help" label="Liên hệ khẩn cấp" value={contactCount} detail={contactDetail} onClick={openContacts} />
    </div>
    <div className="dashboard-grid">
      <section className="panel family-panel">
        <PanelHeading title="Hồ sơ người thân" action={<button className="text-action" onClick={() => openProfiles()}>Xem hồ sơ <Icon name="arrow" size={15} /></button>} />
        {profiles?.length ? <ProfileList profiles={profiles.slice(0, 3)} selectedId={profile?.id} accountId={accountId} select={openProfiles} /> : (
          profileError ? <p className="field-note">Dùng nút Tải lại ở đầu trang để thử lại.</p> : profiles
            ? <EmptyState icon="users" title="Chưa có hồ sơ" action={<button className="outline-button" onClick={addProfile}>Thêm hồ sơ</button>}>Lưu thông tin về người thân bạn đang chăm sóc.</EmptyState>
            : <p className="field-note" role="status">Đang tải hồ sơ…</p>
        )}
      </section>
      <section className="panel">
        <PanelHeading title="Camera trực tiếp" action={<button className="text-action" onClick={openCameraList}>Danh sách camera <Icon name="arrow" size={15} /></button>} />
        {cameraError ? <EmptyState icon="camera" title="Chưa tải được camera">Mở danh sách camera để tải lại.</EmptyState> : camera ? <div className="overview-camera">
          <span className="feature-icon"><Icon name="camera" size={20} /></span>
          <div><strong>{camera.name}</strong><p className="field-note">{cameraStatus}</p></div>
          <button className="outline-button" onClick={() => openCamera(camera.id)}>Mở camera</button>
        </div> : cameras ? <EmptyState icon="camera" title="Chưa có camera">Mở danh sách camera để thêm thiết bị hoặc xem camera được chia sẻ.</EmptyState>
          : <p className="field-note" role="status">Đang tải camera…</p>}
      </section>
    </div>
    <div className="bottom-grid">
      <section className="panel alerts-panel">
        <PanelHeading title="Cảnh báo gần đây" action={<button className="text-action" onClick={openAlerts}>Xem cảnh báo <Icon name="arrow" size={15} /></button>} />
        {alerts.error ? <LoadError title="Không tải được cảnh báo" message={alerts.error} retry={alerts.refresh} /> : !alerts.data
          ? <p className="field-note" role="status">Đang tải cảnh báo…</p> : alerts.data.length === 0
            ? <EmptyState icon="bell" title="Chưa có cảnh báo" />
            : <ul className="record-list">{alerts.data.slice(0, 3).map((alert) => <li className="record" key={alert.id}>
              <strong>{alert.kind === "FALL" ? "Nghi ngờ té ngã" : "Nghi ngờ nằm bất động"}</strong>
              <span className="field-note">{alert.cameraName} · {formatDate(alert.occurredAt)}</span>
            </li>)}</ul>}
      </section>
      <section className="panel quick-panel">
        <PanelHeading title="Truy cập nhanh" />
        <button className="quick-link" onClick={openContacts}><span className="feature-icon"><Icon name="help" /></span><strong>Liên hệ khẩn cấp</strong><Icon name="arrow" size={16} /></button>
        <button className="quick-link" onClick={openAccount}><span className="feature-icon"><Icon name="settings" /></span><strong>Tài khoản</strong><Icon name="arrow" size={16} /></button>
      </section>
    </div>
  </>;
}
