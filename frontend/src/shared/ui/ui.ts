import { useEffect, useRef, useState } from "react";
import { ApiError, errorMessage } from "../../app/api/api";

const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const date = new Intl.DateTimeFormat("vi-VN", { dateStyle: "medium" });

export function formatDate(value: string, dateOnly = false) {
  const instant = new Date(dateOnly ? value + "T00:00:00" : value);
  return Number.isNaN(instant.valueOf()) ? "—" : (dateOnly ? date : dateTime).format(instant);
}

export function useResource<T>(load: (signal: AbortSignal) => Promise<T>, keys: readonly unknown[], pollMs?: number) {
  const [result, setResult] = useState<{ keys?: readonly unknown[]; data?: T; failure?: { message: string; status?: number } }>({});
  const matches = (snapshot?: readonly unknown[]) =>
    snapshot?.length === keys.length && keys.every((value, index) => Object.is(snapshot[index], value));
  const [revision, setRevision] = useState(0);
  const generation = useRef(0);

  useEffect(() => {
    const controller = new AbortController();
    const current = generation.current;
    const canApply = () => !controller.signal.aborted && current === generation.current;
    let running = false;
    async function read() {
      if (running) return;
      running = true;
      try {
        const result = await load(controller.signal);
        if (canApply()) setResult({ keys, data: result });
      } catch (error) {
        if (canApply()) setResult((previous) => ({ keys, data: matches(previous.keys) ? previous.data : undefined, failure: {
          message: errorMessage(error), status: error instanceof ApiError ? error.status : undefined,
        } }));
      } finally {
        running = false;
      }
    }
    void read();
    const timer = pollMs ? window.setInterval(() => void read(), pollMs) : undefined;
    return () => {
      controller.abort();
      window.clearInterval(timer);
    };
  }, [...keys, revision, pollMs]);

  function refresh() {
    generation.current++;
    setRevision((version) => version + 1);
  }

  function update(transform: (data: T | undefined) => T) {
    setResult((previous) => ({ keys, data: transform(matches(previous.keys) ? previous.data : undefined) }));
    refresh();
  }

  const visible = matches(result.keys) ? result : {};
  return { data: visible.data, error: visible.failure?.message ?? "", status: visible.failure?.status, refresh, update };
}
