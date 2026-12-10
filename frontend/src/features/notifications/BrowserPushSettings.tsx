import { useState } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api } from "../../app/api/api";
import { CareContent, CarePanel } from "../../shared/ui/CareUi";
import { useResource } from "../../shared/ui/ui";

const cacheName = "shealthy-notification-preference";
const marker = "/.shealthy-push-enabled";

async function localPreference(enabled: boolean) {
  if (!("caches" in window)) return;
  if (!enabled) { await caches.delete(cacheName); return; }
  const cache = await caches.open(cacheName);
  await cache.put(marker, new Response("enabled"));
}

export async function disableLocalPush() {
  await localPreference(false);
  if (!("serviceWorker" in navigator)) return;
  const registration = await navigator.serviceWorker.getRegistration();
  const subscription = await registration?.pushManager?.getSubscription();
  await subscription?.unsubscribe();
}

function vapidKey(value: string) {
  const base64 = value.replaceAll("-", "+").replaceAll("_", "/");
  return Uint8Array.from(atob(base64), (letter) => letter.charCodeAt(0));
}

export function BrowserPushSettings({ api }: { api: Api }) {
  const setting = useResource(api.pushSettings, [api]);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");

  async function enable(mode: string, key: string | null) {
    setBusy(true); setMessage("");
    let subscription: PushSubscription | null = null;
    try {
      if (mode === "mock") {
        await api.registerPush("https://fcm.googleapis.com/fcm/send/shealthy-mock-" + crypto.randomUUID());
        setMessage("Đã bật mô phỏng Web Push cho phiên này.");
      } else {
        if (!window.isSecureContext || !("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window) || !key) {
          throw new Error("Trình duyệt hoặc kết nối hiện tại chưa hỗ trợ Web Push.");
        }
        const permission = await Notification.requestPermission();
        if (permission !== "granted") throw new Error("Trình duyệt chưa cấp quyền. Bạn có thể thay đổi quyền trong cài đặt trang.");
        await navigator.serviceWorker.register("/shealthy-push.js", { scope: "/" });
        const registration = await navigator.serviceWorker.ready;
        const publicKey = vapidKey(key);
        subscription = await registration.pushManager.getSubscription();
        const oldKey = subscription?.options.applicationServerKey;
        if (subscription && (!oldKey || String(new Uint8Array(oldKey)) !== String(publicKey))) {
          await subscription.unsubscribe(); subscription = null;
        }
        subscription ??= await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: publicKey });
        await api.registerPush(subscription.endpoint);
        await localPreference(true);
        setMessage("Đã bật thông báo trên trình duyệt này.");
      }
    } catch (error) {
      if (subscription) {
        await disableLocalPush().catch(() => {});
        if (!(error instanceof ApiError && error.status === 401)) await api.unregisterPush().catch(() => {});
      }
      setMessage(errorMessage(error));
    } finally { setBusy(false); setting.refresh(); }
  }

  async function disable() {
    setBusy(true); setMessage("");
    try {
      await disableLocalPush();
      await api.unregisterPush();
      setMessage("Đã tắt thông báo trên trình duyệt này.");
    } catch (error) { setMessage(errorMessage(error)); }
    finally { setBusy(false); setting.refresh(); }
  }

  return <CarePanel title="Thông báo trên thiết bị">
    <CareContent resource={setting}>{(data) => !data.available ? <p className="field-note">Thông báo trình duyệt hiện chưa khả dụng.</p> : <>
      <p className="field-note">{data.mode === "mock" ? "Chế độ mô phỏng" : data.subscribed ? "Đang bật cho phiên đăng nhập này" : "Chưa bật cho trình duyệt này"}</p>
      <button className={data.subscribed ? "outline-button" : "primary-button"} disabled={busy} onClick={() => data.subscribed ? void disable() : void enable(data.mode, data.publicKey)}>
        {data.subscribed ? "Tắt thông báo trên thiết bị" : data.mode === "mock" ? "Bật mô phỏng Web Push" : "Bật thông báo trên thiết bị"}
      </button>
    </>}</CareContent>
    {message && <p className="field-note push-feedback" role="status">{message}</p>}
  </CarePanel>;
}

