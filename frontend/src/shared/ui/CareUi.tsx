import { useRef, useState } from "react";
import type { FormEvent, ReactNode } from "react";
import { errorMessage } from "../../app/api/api";
import { LoadError, PanelHeading } from "./ManagementUi";
import "./care.css";

const dateFormat = new Intl.DateTimeFormat("sv-SE", {
  timeZone: "Asia/Ho_Chi_Minh", year: "numeric", month: "2-digit", day: "2-digit",
  hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23",
});

export function vietnamTime(value: string | Date = new Date()) {
  return dateFormat.format(new Date(value)).replace(" ", "T");
}

export function dateOffset(day: string, offset: number) {
  const date = new Date(day + "T00:00:00Z");
  date.setUTCDate(date.getUTCDate() + offset);
  return date.toISOString().slice(0, 10);
}

export function instant(local: string, previous?: string) {
  if (previous && vietnamTime(previous) === local) return previous;
  return new Date(local + "+07:00").toISOString();
}

export function CarePanel({ title, action, children }: { title: string; action?: ReactNode; children: ReactNode }) {
  return <section className="panel management-panel">
    <PanelHeading title={title} action={action} />{children}
  </section>;
}

export function CareContent<T>({ resource, children }: {
  resource: { data?: T; error: string; refresh: () => void }; children: (data: T) => ReactNode;
}) {
  if (resource.error) return <LoadError message={resource.error} retry={resource.refresh} />;
  return resource.data === undefined ? <p role="status" className="field-note">Đang tải…</p> : children(resource.data);
}

export type CareField = {
  name: string; label: string; type?: string; value?: string | number | boolean | null;
  required?: boolean; max?: number | string; min?: number | string; step?: number | string;
  options?: readonly (readonly [string, string])[];
};

const textValue = (value: CareField["value"]) => typeof value === "boolean" ? "" : value ?? "";

export function CareForm({ title, fields, save, close, children, submitLabel = "Lưu" }: {
  title: string; fields: CareField[]; save: (data: FormData) => Promise<void>; close?: () => void;
  children?: ReactNode; submitLabel?: string;
}) {
  const pending = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending.current) return;
    pending.current = true;
    setBusy(true);
    setError("");
    try {
      await save(new FormData(event.currentTarget));
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return <form className="management-form care-form" onSubmit={(event) => void submit(event)}>
    <h3>{title}</h3>
    <fieldset disabled={busy}>
      {fields.map((field) => <label key={field.name} className={field.type === "checkbox" ? "checkbox-field" : ""}>
        {field.type !== "checkbox" && field.label}
        {field.options ? <select name={field.name} aria-label={field.label} defaultValue={textValue(field.value)} required={field.required}>
          {field.options.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
        </select> : field.type === "textarea" ? <textarea name={field.name} aria-label={field.label} defaultValue={textValue(field.value)}
          required={field.required} maxLength={typeof field.max === "number" ? field.max : undefined} rows={3} />
          : field.type === "checkbox" ? <><input type="checkbox" name={field.name} defaultChecked={field.value === true} />{field.label}</>
          : <input name={field.name} aria-label={field.label} type={field.type ?? "text"} defaultValue={textValue(field.value)}
            required={field.required} min={field.min} max={field.max} step={field.step}
            maxLength={(!field.type || field.type === "text") && typeof field.max === "number" ? field.max : undefined} />}
      </label>)}
      {children}
    </fieldset>
    {error && <p className="inline-error" role="alert">{error}</p>}
    <div className="record-actions">
      <button className="primary-button" disabled={busy}>{busy ? "Đang lưu…" : submitLabel}</button>
      {close && <button className="outline-button" type="button" onClick={close} disabled={busy}>Hủy</button>}
    </div>
  </form>;
}

export const fieldText = (data: FormData, name: string) => String(data.get(name) ?? "").trim();
export const optional = (data: FormData, name: string) => fieldText(data, name) || null;
export const pairs = <T extends string>(labels: Record<T, string>) => Object.entries(labels) as [T, string][];

export function downloadFile(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = name;
  anchor.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

