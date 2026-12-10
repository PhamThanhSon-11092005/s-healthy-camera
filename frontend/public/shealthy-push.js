const cacheName = "shealthy-notification-preference";
const marker = "/.shealthy-push-enabled";

self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (event) => event.waitUntil(self.clients.claim()));

self.addEventListener("push", (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(cacheName);
    if (!await cache.match(marker)) return;
    await self.registration.showNotification("S-Healthy", {
      body: "Bạn có thông báo chăm sóc mới.",
      tag: "shealthy-care-notification",
      icon: "/icon-light-32x32.png",
    });
  })());
});

self.addEventListener("notificationclick", (event) => {
  event.notification.close();
  event.waitUntil((async () => {
    const url = new URL("/#notifications", self.location.origin).href;
    const clients = await self.clients.matchAll({ type: "window", includeUncontrolled: true });
    const existing = clients.find((client) => new URL(client.url).origin === self.location.origin);
    if (existing) { await existing.navigate(url); await existing.focus(); }
    else await self.clients.openWindow(url);
  })());
});

