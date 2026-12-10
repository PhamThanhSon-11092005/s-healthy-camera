import { useEffect, useRef, useState } from "react";
import { errorMessage } from "../../app/api/api";
import type { AiAlert, Api, MonitorEvidence, Profile } from "../../app/api/api";
import { Icon } from "../../shared/ui/DesignIcons";
import { EmptyState, LoadError, PanelHeading } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";
import "./ai-alerts.css";

const statuses: Record<string, string> = {
  OPEN: "Chờ tiếp nhận", ACKNOWLEDGED: "Đã tiếp nhận", IN_PROGRESS: "Đang xử lý",
  RESOLVED: "Đã giải quyết", CLOSED: "Đã đóng", AWAITING_DIGIT: "Chờ bấm phím",
  COMPLETED: "Đã kết thúc", NO_RESPONSE: "Không có xác nhận", CANCELLED: "Đã hủy",
};

const signals = [
  { field: "hipPercent", label: "Hông, % chiều cao ảnh (tăng xuống)", max: 100, color: "#2875ba" },
  { field: "torsoDegrees", label: "Góc thân, ° (0° là thẳng đứng)", max: 90, color: "#7c4cab" },
  { field: "motion", label: "Chuyển động, chiều dài thân/giây", max: 1, color: "#247864" },
] as const;

function SignalChart({ evidence }: { evidence: MonitorEvidence }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const [selected, setSelected] = useState(evidence.samples.length - 1);
  const sample = evidence.samples[Math.min(selected, evidence.samples.length - 1)];

  useEffect(() => {
    const canvas = ref.current;
    if (!canvas) return;
    const context = canvas.getContext("2d");
    if (!context) return;
    const min = Math.min(-1, ...evidence.samples.map(({ seconds }) => seconds));
    const max = Math.max(0, ...evidence.samples.map(({ seconds }) => seconds));
    const pixelRatio = window.devicePixelRatio || 1;

    function draw() {
      if (!canvas || !context || !sample) return;
      const width = canvas.clientWidth;
      const height = 255;
      canvas.width = width * pixelRatio;
      canvas.height = height * pixelRatio;
      context.scale(pixelRatio, pixelRatio);
      const left = 29;
      const right = Math.max(left + 1, width - 18);
      const x = (seconds: number) => left + (seconds - min) / (max - min) * (right - left);
      context.font = "12px system-ui";
      for (const [index, signal] of signals.entries()) {
        const top = 23 + 74 * index;
        const bottom = top + 41;
        const limit = Math.max(signal.max, ...evidence.samples.map((entry) => entry[signal.field]));
        const y = (value: number) => signal.field === "hipPercent"
          ? top + value / limit * (bottom - top) : bottom - value / limit * (bottom - top);
        context.fillStyle = "#323a49";
        context.fillText(signal.label, left, top - 6, Math.max(1, right - left));
        context.fillText((signal.field === "hipPercent" ? 0 : limit).toFixed(0), 2, top + 5);
        context.fillText((signal.field === "hipPercent" ? limit : 0).toFixed(0), 2, bottom + 4);
        context.strokeStyle = "#d9e1eb";
        context.strokeRect(left, top, right - left, bottom - top);
        context.strokeStyle = "#bf353d";
        context.beginPath();
        context.moveTo(x(0), top);
        context.lineTo(x(0), bottom);
        context.stroke();
        context.strokeStyle = signal.color;
        context.lineWidth = 2;
        context.beginPath();
        evidence.samples.forEach((entry, i) => {
          if (i === 0 || entry.seconds - evidence.samples[i - 1].seconds > 0.55) context.moveTo(x(entry.seconds), y(entry[signal.field]));
          else context.lineTo(x(entry.seconds), y(entry[signal.field]));
        });
        context.stroke();
        context.fillStyle = signal.color;
        context.beginPath();
        context.arc(x(sample.seconds), y(sample[signal.field]), 3, 0, Math.PI * 2);
        context.fill();
        context.lineWidth = 1;
      }
      context.fillStyle = "#323a49";
      context.fillText(`${min.toFixed(1)} s`, left, 241);
      context.fillText("0 s · phát hiện", Math.max(left, x(0) - 90), 241);
    }

    const resize = new ResizeObserver(draw);
    resize.observe(canvas);
    draw();
    return () => resize.disconnect();
  }, [evidence, sample]);

  return <div className="ai-signals">
    <canvas ref={ref} aria-label="Biểu đồ hông, góc thân và mức chuyển động quanh lúc phát hiện, vạch đỏ là mốc 0 giây" />
    <label className="ai-sample">
      Chọn mẫu tín hiệu
      <input type="range" min={0} max={evidence.samples.length - 1} value={selected}
        onChange={(event) => setSelected(Number(event.target.value))} />
    </label>
    {sample && <p className="field-note">Mốc {sample.seconds.toFixed(2)} giây · Hông {sample.hipPercent.toFixed(1)}% ·
      Góc thân {sample.torsoDegrees.toFixed(1)}° · Chuyển động {sample.motion.toFixed(2)} chiều dài thân/giây</p>}
    <p className="field-note">Hông hạ {evidence.hipDropTorso.toFixed(2)} chiều dài thân ·
      Tư thế thấp {evidence.lowSeconds.toFixed(2)} giây · Ít cử động {evidence.stillSeconds.toFixed(2)} giây</p>
  </div>;
}

function AlertItem({ alert, profiles, api, onChange }: {
  alert: AiAlert; profiles: Profile[]; api: Api; onChange: (alert: AiAlert) => void;
}) {
  const [profile, setProfile] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [checking, setChecking] = useState(false);
  const [result, setResult] = useState("");
  const fall = alert.kind === "FALL";
  const pendingHistoricalReview = alert.voiceState === "HISTORICAL" && !alert.checkedAt;
  const needsAttention = (fall && alert.status === "OPEN") || pendingHistoricalReview;
  const title = fall ? "Nghi ngờ té ngã" : "Nghi ngờ nằm bất động";
  const heading = useRef<HTMLHeadingElement>(null);
  const checkButton = useRef<HTMLButtonElement>(null);

  function focusHeading() {
    heading.current?.focus({ preventScroll: true });
  }

  function closeCheck() {
    setChecking(false);
    window.requestAnimationFrame(() => checkButton.current?.focus());
  }
  async function act(request: () => Promise<AiAlert>, after?: () => void) {
    setBusy(true);
    setError("");
    try {
      onChange(await request());
      after?.();
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }

  const confirmedByMock = alert.calls.some((call) => call.provider === "mock" && call.confirmedAt !== null);
  const voiceStates: Record<string, string> = {
    PENDING: "Đang liên hệ",
    CONFIRMED: confirmedByMock ? "Đã xác nhận cuộc gọi mô phỏng" : "Đã nhận cảnh báo qua điện thoại",
    HISTORICAL: "Không xếp cuộc gọi tự động vì sự kiện đến muộn hoặc được gửi lại",
    NO_CONTACT: "Chưa gọi được · Chưa có liên hệ phù hợp đã đồng ý",
    UNREACHABLE: "Chưa liên hệ được", PROVIDER_UNAVAILABLE: "Chưa gọi được · Dịch vụ thoại chưa cấu hình",
    PROVIDER_UNKNOWN: "Chưa rõ kết quả gửi cuộc gọi", EVENT_DISABLED: "Chưa gọi được · Loại cảnh báo chưa bật gọi",
  };

  return <article className={`ai-alert${needsAttention ? " ai-alert-urgent" : ""}`}>
    <div className="panel-title">
      <h3 ref={heading} tabIndex={-1}><span className="feature-icon"><Icon name={fall ? "activity" : "bell"} size={18} /></span>{title}</h3>
      <span role="status" className={`pill${alert.status === "OPEN" ? " pill-warn" : ""}`}>{statuses[alert.status] ?? alert.status}</span>
    </div>
    <dl className="alert-meta">
      <div><dt>Camera</dt><dd>{alert.cameraName}</dd></div>
      <div><dt>Thời điểm phát hiện</dt><dd>{formatDate(alert.occurredAt)}</dd></div>
      <div><dt>Người thân</dt><dd>{alert.profileName ?? "Chưa xác định"}</dd></div>
    </dl>
    {alert.voiceState && voiceStates[alert.voiceState] && <p className="field-note" role="status"><strong>Cuộc gọi khẩn cấp</strong> · {voiceStates[alert.voiceState]}</p>}
    {pendingHistoricalReview && <p className="field-note"><strong>Chưa kiểm tra người thân.</strong> Hãy kiểm tra và ghi kết quả.</p>}
    {alert.acknowledgedAt && <p className="field-note">Tiếp nhận trên web lúc {formatDate(alert.acknowledgedAt)}</p>}
    {alert.checkedAt && <p className="field-note multiline"><strong>Kết quả kiểm tra</strong> · {formatDate(alert.checkedAt)} · {alert.checkResult}</p>}
    {(alert.mayAcknowledge || (alert.mayCheck && !checking)) && <div className="record-actions ai-alert-actions">
      {alert.mayAcknowledge && <button className="primary-button" disabled={busy}
        onClick={() => void act(() => api.acknowledgeAiAlert(alert.id), focusHeading)}>Tiếp nhận cảnh báo</button>}
      {alert.mayCheck && !checking && <button ref={checkButton} className={alert.mayAcknowledge ? "outline-button" : "primary-button"} disabled={busy} onClick={() => {
        setResult(alert.checkResult ?? ""); setChecking(true);
      }}>{alert.checkedAt ? "Cập nhật kết quả kiểm tra" : "Ghi kết quả kiểm tra"}</button>}
    </div>}
    {alert.mayCheck && checking && <form className="management-form" onSubmit={(event) => {
      event.preventDefault();
      if (result.trim()) void act(() => api.checkAiAlert(alert.id, result.trim()), closeCheck);
    }}>
      <label>Kết quả kiểm tra<textarea autoFocus required rows={3} maxLength={1000} value={result} onChange={(event) => setResult(event.target.value)} /></label>
      <div className="record-actions">
        <button className="primary-button" disabled={busy || !result.trim()}>Lưu kết quả</button>
        <button type="button" className="outline-button" disabled={busy} onClick={closeCheck}>Hủy</button>
      </div>
    </form>}
    {alert.mayLink && profiles.length > 0 && <div className="management-toolbar ai-alert-actions">
      <label>Hồ sơ người thân<select value={profile} onChange={(event) => setProfile(event.target.value)}>
        <option value="">Chọn hồ sơ người thân</option>
        {profiles.map((item) => <option key={item.id} value={item.id}>{item.fullName}</option>)}
      </select></label>
      <button className="outline-button" disabled={busy || !profile}
        onClick={() => void act(() => api.linkAiAlert(alert.id, profile), focusHeading)}>Gắn hồ sơ</button>
    </div>}
    {error && <p className="inline-error" role="alert">{error}</p>}
    <div className="ai-alert-details">
      <details><summary>Xem biểu đồ tín hiệu</summary><SignalChart evidence={alert.evidence} /></details>
      {alert.continuedAt && alert.continuationEvidence && <details>
        <summary>Diễn biến nằm bất động · {formatDate(alert.continuedAt)}</summary>
        <SignalChart evidence={alert.continuationEvidence} />
      </details>}
      {alert.calls.length > 0 && <div className="ai-call-history"><h4>Lịch sử cuộc gọi</h4><ul className="ai-calls" aria-label="Lịch sử cuộc gọi">
        {alert.calls.map((call) => <li key={call.id}>{call.provider === "twilio" ? "Cuộc gọi Twilio" : "Cuộc gọi mô phỏng"} {call.attempt} ·
          {" "}{call.providerState === "QUEUED" ? "Chờ gửi" : call.providerState === "IN_FLIGHT" ? "Đang gửi"
            : call.providerState === "UNKNOWN" ? "Chưa xác định kết quả gửi" : statuses[call.status] ?? call.status}
          {call.contactName && <> · {call.contactName}</>}
          {(call.submittedAt ?? call.queuedAt) && <> · {formatDate((call.submittedAt ?? call.queuedAt)!)}</>}
          {call.confirmedAt ? <> · {call.contactName ?? "Người nhận"} bấm 1 lúc {formatDate(call.confirmedAt)}</>
            : call.finishedAt && <> · Kết thúc lúc {formatDate(call.finishedAt)}</>}</li>)}
      </ul></div>}
    </div>
  </article>;
}

export function AiAlerts({ api, profiles, accountId, openIncidents }: {
  api: Api; profiles: Profile[]; accountId: string; openIncidents: () => void;
}) {
  const [offset, setOffset] = useState(0);
  const alerts = useResource((signal) => api.aiAlerts(offset, signal), [api, offset], 6_000);
  return <section className="panel-stack ai-alerts">
    <PanelHeading title="Danh sách cảnh báo" action={<button className="outline-button" onClick={openIncidents}>Xem sự cố đã ghi nhận</button>} />
    {alerts.error ? <LoadError title="Không tải được cảnh báo" message={alerts.error} retry={alerts.refresh} /> : !alerts.data
      ? <p className="field-note" role="status">Đang tải cảnh báo…</p> : alerts.data.length === 0
        ? <div className="panel"><EmptyState icon="bell" title="Chưa có cảnh báo">Cảnh báo té ngã hoặc nằm bất động từ camera sẽ xuất hiện ở đây.</EmptyState></div> : alerts.data.map((item) =>
          <AlertItem key={item.id} alert={item} api={api} profiles={profiles.filter((profile) => profile.ownerAccountId === accountId)}
            onChange={(updated) => alerts.update((items) => (items ?? []).map((entry) => entry.id === item.id ? updated : entry))} />)}
    {(offset > 0 || alerts.data?.length === 30) && <div className="record-actions">
      <button className="outline-button" disabled={offset === 0} onClick={() => setOffset(Math.max(0, offset - 30))}>Trang trước</button>
      <button className="outline-button" disabled={alerts.data?.length !== 30} onClick={() => setOffset(offset + 30)}>Trang sau</button>
    </div>}
  </section>;
}

