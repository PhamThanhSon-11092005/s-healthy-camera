import { useEffect, useId, useRef, useState } from "react";
import type { ReactNode } from "react";
import { errorMessage } from "../../app/api/api";
import { Icon } from "./DesignIcons";
import type { IconName } from "./DesignIcons";

export function PanelHeading({ title, action }: { title: string; action?: ReactNode }) {
  return <div className="panel-title"><h2>{title}</h2>{action}</div>;
}

export function EmptyState({ title, icon, action, children }: {
  title: string; icon: IconName; action?: ReactNode; children?: ReactNode;
}) {
  return <div className="empty-state">
    <span className="feature-icon"><Icon name={icon} size={20} /></span>
    <div><strong>{title}</strong>{children && <p className="field-note">{children}</p>}</div>
    {action && <div className="empty-action">{action}</div>}
  </div>;
}

export function LoadError({ title = "Không tải được dữ liệu", message, retry }: { title?: string; message: string; retry: () => void }) {
  return <div className="notice load-error" role="alert">
    <div><strong>{title}</strong><p>{message}</p></div>
    <button type="button" className="outline-button" onClick={retry}>Tải lại</button>
  </div>;
}

export function ConfirmationDialog({ title, children, action, cancel, confirm }: {
  title: string; children: ReactNode; action: string; cancel: () => void; confirm: () => Promise<void>;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const detailId = useId();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);

  async function submit() {
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      await confirm();
      cancel();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setBusy(false);
    }
  }

  return <dialog ref={dialog} className="panel confirm-dialog" aria-labelledby={titleId} aria-describedby={detailId}
    onCancel={(event) => { event.preventDefault(); if (!busy) cancel(); }}>
    <h2 id={titleId}>{title}</h2>
    <div id={detailId} className="field-note">{children}</div>
    {error && <p className="inline-error" role="alert">{error}</p>}
    <div className="record-actions">
      <button type="button" className="button button-secondary" autoFocus disabled={busy} onClick={cancel}>Hủy</button>
      <button type="button" className="button button-danger" disabled={busy} onClick={() => void submit()}>{busy ? "Đang xử lý…" : action}</button>
    </div>
  </dialog>;
}

export function PageControls({ page, total, select }: { page: number; total?: number; select: (page: number) => void }) {
  if (page === 0 && (total ?? 0) <= 1) return null;
  return <div className="panel-actions history-pagination">
    <button className="outline-button" disabled={page === 0} onClick={() => select(page - 1)}>Trang trước</button>
    <span>Trang {page + 1}{total ? ` / ${total}` : ""}</span>
    <button className="outline-button" disabled={total === undefined || page + 1 >= total} onClick={() => select(page + 1)}>Trang sau</button>
  </div>;
}
