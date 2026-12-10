import { useState } from "react";
import { errorMessage } from "../../app/api/api";
import type { Api, CareNotification, Profile } from "../../app/api/api";
import { EmptyState, LoadError } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";
import { notificationRoute } from "../../app/careNavigation";
import type { CareRoute } from "../../app/careNavigation";

const labels: Record<string, string> = {
  SOS_REQUESTED: "Có yêu cầu SOS",
  SOS_ACKNOWLEDGED: "Yêu cầu SOS đã được tiếp nhận",
  INCIDENT_OPENED: "Có sự cố mới",
  CAMERA_AI_ALERT: "Có cảnh báo AI từ camera",
  INCIDENT_STATUS_CHANGED: "Sự cố đã đổi trạng thái",
  MEDICATION_DUE: "Đến giờ dùng thuốc",
  APPOINTMENT_DUE: "Sắp đến lịch tái khám",
  SHIFT_ASSIGNED: "Có ca chăm sóc được phân công",
  HANDOVER_SUBMITTED: "Có bàn giao ca mới",
  HANDOVER_ACCEPTED: "Bàn giao ca đã được tiếp nhận",
};

export function Notifications({ api, profiles, onRead, openCare, openAlerts }: {
  api: Api; profiles?: Profile[]; onRead: () => void; openCare: (route: CareRoute) => void; openAlerts: () => void;
}) {
  const [page, setPage] = useState(0);
  const [reading, setReading] = useState("");
  const [error, setError] = useState("");
  const notifications = useResource((signal) => api.notifications(signal, page), [api, page], 30_000);
  const current = notifications.data?.page === page ? notifications.data : undefined;

  async function markRead(notification: CareNotification) {
    setReading(notification.id);
    setError("");
    try {
      await api.markNotificationRead(notification.id);
      notifications.refresh();
      onRead();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setReading("");
    }
  }

  function goToPage(nextPage: number) {
    setError("");
    setPage(nextPage);
  }

  return (
    <section className="panel" aria-label="Thông báo trong ứng dụng">
      {notifications.error && <LoadError title="Không tải được thông báo" message={notifications.error} retry={notifications.refresh} />}
      {error && <p className="inline-error" role="alert">{error}</p>}
      {!notifications.error && !current && <p role="status">Đang tải thông báo…</p>}
      {!notifications.error && current?.items.length === 0 && <EmptyState icon="bell" title="Chưa có thông báo" />}
      {!notifications.error && !!current?.items.length && <ul className="record-list notification-list">
        {current.items.map((notification) => {
          const route = notification.profileId ? notificationRoute(notification.kind, notification.profileId, notification.resourceId) : undefined;
          return <li className="record notification-record" key={notification.id}>
          <div>
            <strong>{labels[notification.kind] ?? "Thông báo chăm sóc"}</strong>
            <p>{notification.profileId ? (profiles?.find((profile) => profile.id === notification.profileId)?.fullName ?? "Hồ sơ người thân") : "Camera"} · {formatDate(notification.createdAt)}</p>
          </div>
          <div className="record-actions">{route && <button className="outline-button" onClick={() => openCare(route)}>Mở chi tiết</button>}
          {notification.kind === "CAMERA_AI_ALERT" && <button className="outline-button" onClick={openAlerts}>Mở cảnh báo AI</button>}
          {notification.readAt ? <span className="pill">Đã đọc</span> : <button className="outline-button" disabled={!!reading} onClick={() => void markRead(notification)}>
            {reading === notification.id ? "Đang lưu…" : "Đánh dấu đã đọc"}
          </button>}</div>
        </li>;})}
      </ul>}
      {(page > 0 || (current?.totalPages ?? 0) > 1) && <div className="panel-actions notification-pagination">
        <button className="outline-button" disabled={page === 0 || !!reading} onClick={() => goToPage(page - 1)}>Trang trước</button>
        <span>Trang {page + 1}{current?.totalPages ? ` / ${current.totalPages}` : ""}</span>
        <button className="outline-button" disabled={!current || page + 1 >= current.totalPages || !!reading} onClick={() => goToPage(page + 1)}>Trang sau</button>
      </div>}
    </section>
  );
}
