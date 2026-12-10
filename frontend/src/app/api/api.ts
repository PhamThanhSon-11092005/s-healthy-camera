import type { Address, AddressInput, CameraInput, Caregiver, Incident, IncidentEvent, IncidentTransition } from "./careTypes";
import { profileCareApi } from "./profileCareApi";

export type AuthSession = {
  accessToken: string;
  expiresAt: string;
  user: { id: string; fullName: string; email: string };
};

export type ProfileInput = {
  fullName: string;
  dateOfBirth: string;
  ageGroup: "ELDERLY" | "CHILD" | "ADULT";
  gender: "MALE" | "FEMALE" | "OTHER" | "UNSPECIFIED";
  medicalNotes: string | null;
};

export type Profile = ProfileInput & { id: string; ownerAccountId: string; updatedAt: string };

export type Camera = {
  id: string;
  profileId: string | null;
  ownerAccountId: string;
  name: string;
  enabled: boolean;
  credentialsConfigured: boolean;
  updatedAt: string;
};

export type CameraStatus = {
  state: "NOT_CONNECTED" | "CONNECTING" | "ONLINE" | "OFFLINE" | "ERROR" | "DISABLED";
  checkedAt: string | null;
};
export type PoseFrame = { mediaTimeMs: number; poses: { points: { index: number; x: number; y: number }[]; profileName: string | null }[] };

export type StreamSession = { id: string; streamToken: string; expiresAt: string; playlist: string };
export type CameraViewer = { userId: string; fullName: string; email: string };
export type FaceMatch = { profileId: string | null; fullName: string | null };
export type MonitorEvidence = {
  samples: { seconds: number; hipPercent: number; torsoDegrees: number; motion: number }[];
  hipDropTorso: number; lowSeconds: number; stillSeconds: number;
};
export type AiAlert = {
  id: string; cameraId: string; cameraName: string; kind: "FALL" | "IMMOBILITY"; occurredAt: string;
  continuedAt: string | null; evidence: MonitorEvidence; continuationEvidence: MonitorEvidence | null;
  profileId: string | null; profileName: string | null; incidentId: string | null; status: string;
  acknowledgedAt: string | null; mayAcknowledge: boolean; mayLink: boolean;
  calls: { id: string; attempt: number; status: string; confirmedAt: string | null; provider: string; providerState: string;
    contactName: string | null; queuedAt: string | null; submittedAt: string | null; finishedAt: string | null }[];
  voiceState: string | null; checkedAt: string | null; checkResult: string | null; mayCheck: boolean;
};
export type ContactInput = { fullName: string; phone: string; relationship: string; priority: number; voiceConsent: boolean; cameraFallback: boolean };
export type Contact = ContactInput & { id: string };

export type CareNotification = { id: string; kind: string; profileId: string | null; resourceId: string | null; createdAt: string; readAt: string | null };
export type HistoryPage<T> = { items: T[]; page: number; totalElements: number; totalPages: number };

export class ApiError extends Error {
  constructor(readonly status: number, detail: string) {
    super(detail);
  }
}

const messages: Record<number, string> = {
  400: "Thông tin gửi đi chưa hợp lệ.",
  401: "Vui lòng đăng nhập lại.",
  403: "Bạn không có quyền thực hiện thao tác này.",
  404: "Không tìm thấy mục này hoặc quyền truy cập đã thay đổi.",
  409: "Không thể thực hiện thao tác với trạng thái hiện tại.",
  410: "Phiên xem đã kết thúc.",
  429: "Camera đang có quá nhiều phiên xem. Hãy thử lại sau.",
  502: "Không kết nối được với máy chủ S-Healthy.",
  503: "Dịch vụ hiện chưa sẵn sàng.",
};

export type Options = {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  body?: unknown;
  signal?: AbortSignal;
  keepalive?: boolean;
  streamToken?: string;
  requestId?: string;
  blob?: boolean;
  noContent?: boolean;
};

async function request<T>(path: string, options: Options = {}, token?: string): Promise<T> {
  const headers = new Headers({ Accept: "application/json" });
  const multipart = options.body instanceof FormData;
  if (options.blob) headers.set("Accept", "*/*");
  if (options.body !== undefined && !multipart) headers.set("Content-Type", "application/json");
  if (token) headers.set("Authorization", "Bearer " + token);
  if (options.streamToken) headers.set("X-Stream-Token", options.streamToken);
  if (options.requestId) headers.set("Idempotency-Key", options.requestId);
  const timeout = AbortSignal.timeout(20_000);
  const signal = options.signal ? AbortSignal.any([options.signal, timeout]) : timeout;
  let response: Response;
  try {
    response = await fetch("/api/v1" + path, {
      method: options.method ?? "GET",
      headers,
      body: multipart ? options.body as FormData : options.body === undefined ? undefined : JSON.stringify(options.body),
      cache: "no-store",
      credentials: "omit",
      redirect: "error",
      signal,
      keepalive: options.keepalive,
    });
  } catch (error) {
    if (options.signal?.aborted) throw error;
    throw new ApiError(0, "Không thể kết nối với S-Healthy. Vui lòng thử lại.");
  }
  if (!response.ok) {
    if (response.status === 502 && path.startsWith("/cameras/")) {
      throw new ApiError(502, "Không nhận được video từ nguồn camera hoặc dịch vụ video chưa sẵn sàng.");
    }
    throw new ApiError(response.status, messages[response.status] ?? "Yêu cầu thất bại. Vui lòng thử lại.");
  }
  if (response.status === 204 || options.noContent || path === "/auth/logout") return undefined as T;
  if (options.blob) return await response.blob() as T;
  return response.json() as Promise<T>;
}

export async function login(email: string, password: string): Promise<AuthSession> {
  try {
    return await request<AuthSession>("/auth/login", { method: "POST", body: { email, password } });
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      throw new ApiError(401, "Email hoặc mật khẩu chưa đúng.");
    }
    throw error;
  }
}

export async function register(fullName: string, email: string, password: string) {
  try {
    return await request<AuthSession["user"]>("/auth/register", { method: "POST", body: { fullName, email, password } });
  } catch (error) {
    if (error instanceof ApiError && error.status === 409) {
      throw new ApiError(409, "Email đã được đăng ký. Hãy đăng nhập hoặc dùng email khác.");
    }
    throw error;
  }
}

export function createApi(session: AuthSession, expire: () => void) {
  const pending = new Map<Promise<StreamSession>, string>();
  const streams = new Map<string, string>();
  const stopping = new Map<string, Promise<void>>();
  const streamClosures = new Set<string | undefined>();
  let signingOut = false;

  async function send<T>(path: string, options?: Options) {
    try {
      return await request<T>(path, options, session.accessToken);
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) expire();
      throw error;
    }
  }

  const cameraPath = (id: string) => "/cameras/" + encodeURIComponent(id);
  const sessionsPath = (id: string) => cameraPath(id) + "/stream-sessions";
  const viewerPath = (id: string, userId: string) => cameraPath(id) + "/viewers/" + encodeURIComponent(userId);
  const profilePath = (id: string) => "/profiles/" + encodeURIComponent(id);
  const contactsPath = (id: string) => profilePath(id) + "/emergency-contacts";
  const caregiversPath = (id: string) => profilePath(id) + "/caregivers";
  const incidentsPath = (id: string) => profilePath(id) + "/incidents";
  const incidentPath = (id: string, incidentId: string) => incidentsPath(id) + "/" + encodeURIComponent(incidentId);

  async function address(id: string, signal: AbortSignal) {
    try {
      return await send<Address>(profilePath(id) + "/address", { signal });
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 404) throw error;
      // An absent address and revoked profile access both return 404.
      await send<Profile>(profilePath(id), { signal });
      return null;
    }
  }

  async function startStream(id: string) {
    if (signingOut) throw new ApiError(401, "Đang đăng xuất.");
    if (streamClosures.has(undefined) || streamClosures.has(id)) throw new ApiError(409, "Đang thay đổi cấu hình liên quan đến camera.");
    const creation = send<StreamSession>(sessionsPath(id), { method: "POST" }).then((stream) => {
      streams.set(stream.id, id);
      return stream;
    });
    pending.set(creation, id);
    try {
      return await creation;
    } finally {
      pending.delete(creation);
    }
  }

  async function stopStream(id: string) {
    const current = stopping.get(id);
    if (current) return current;
    const cameraId = streams.get(id);
    if (!cameraId) return;
    const closing = send<void>(sessionsPath(cameraId) + "/" + encodeURIComponent(id), { method: "DELETE", keepalive: true })
      .catch((error: unknown) => {
        if (!(error instanceof ApiError) || ![404, 410].includes(error.status)) throw error;
      });
    stopping.set(id, closing);
    try {
      await closing;
      streams.delete(id);
    } finally {
      stopping.delete(id);
    }
  }

  async function closeStreams(cameraId?: string) {
    const matches = (id: string) => !cameraId || id === cameraId;
    await Promise.allSettled(Array.from(pending).filter(([, id]) => matches(id)).map(([promise]) => promise));
    const results = await Promise.allSettled(Array.from(streams).filter(([, id]) => matches(id)).map(([id]) => stopStream(id)));
    const failure = results.find((result) => result.status === "rejected");
    if (failure) throw failure.reason;
  }

  async function withClosedStreams<T>(cameraId: string | undefined, action: () => Promise<T>) {
    if (streamClosures.has(undefined) || streamClosures.has(cameraId) || (cameraId === undefined && streamClosures.size > 0)) {
      throw new ApiError(409, "Đang xử lý một thay đổi liên quan đến camera.");
    }
    streamClosures.add(cameraId);
    try {
      await closeStreams(cameraId);
      return await action();
    } finally {
      streamClosures.delete(cameraId);
    }
  }

  async function logout() {
    signingOut = true;
    await closeStreams().catch(() => {});
    try {
      await send<void>("/auth/logout", { method: "POST", keepalive: true });
    } finally {
      expire();
    }
  }

  function streamUrl(cameraId: string, stream: StreamSession, path: string) {
    const url = new URL(path, window.location.origin);
    const prefix = "/api/v1" + sessionsPath(cameraId) + "/" + encodeURIComponent(stream.id) + "/hls/";
    if (url.origin !== window.location.origin || !url.pathname.startsWith(prefix) || url.search || url.hash) {
      throw new Error("Đường dẫn video không hợp lệ.");
    }
    const file = url.pathname.slice(prefix.length);
    if (!/^[a-zA-Z0-9_-]+\.(m3u8|mp4|m4s|ts)$/.test(file)) {
      throw new Error("Tệp video không hợp lệ.");
    }
    return url;
  }

  return {
    expire,
    logout,
    startStream,
    stopStream,
    withClosedStreams,
    streamUrl,
    webRtcOffer: (id: string, stream: StreamSession, sdp: string, signal: AbortSignal) =>
      send<{ sdp: string }>(sessionsPath(id) + "/" + encodeURIComponent(stream.id) + "/webrtc",
        { method: "POST", body: { sdp }, streamToken: stream.streamToken, signal }),
    closeWebRtc: (id: string, stream: StreamSession) =>
      send<void>(sessionsPath(id) + "/" + encodeURIComponent(stream.id) + "/webrtc", { method: "DELETE", keepalive: true }),
    poseModel: (id: string, stream: StreamSession, signal: AbortSignal) =>
      send<Blob>(sessionsPath(id) + "/" + encodeURIComponent(stream.id) + "/pose-model",
        { streamToken: stream.streamToken, signal, blob: true }),
    care: (id: string) => profileCareApi(send, id),
    features: (signal: AbortSignal) => send<{ institutionalCareEnabled: boolean }>("/care-features", { signal }),
    pushSettings: (signal: AbortSignal) => send<{ available: boolean; subscribed: boolean; mode: string; publicKey: string | null }>(
      "/browser-push", { signal }),
    registerPush: (endpoint: string) => send<void>("/browser-push", { method: "PUT", body: { endpoint } }),
    unregisterPush: () => send<void>("/browser-push", { method: "DELETE" }),
    profiles: (signal: AbortSignal) => send<Profile[]>("/profiles", { signal }),
    profile: (id: string, signal: AbortSignal) => send<Profile>(profilePath(id), { signal }),
    saveProfile: (body: ProfileInput, id?: string) => send<Profile>(id ? profilePath(id) : "/profiles", {
      method: id ? "PUT" : "POST",
      body,
    }),
    deleteProfile: (id: string) => send<void>(profilePath(id), { method: "DELETE" }),
    address,
    saveAddress: (id: string, body: AddressInput) => send<Address>(profilePath(id) + "/address", { method: "PUT", body }),
    deleteAddress: (id: string) => send<void>(profilePath(id) + "/address", { method: "DELETE" }),
    caregivers: (id: string, signal: AbortSignal) => send<Caregiver[]>(caregiversPath(id), { signal }),
    addCaregiver: (id: string, email: string) => send<Caregiver>(caregiversPath(id), { method: "POST", body: { email } }),
    removeCaregiver: (id: string, userId: string) => send<void>(caregiversPath(id) + "/" + encodeURIComponent(userId), { method: "DELETE" }),
    notifications: (signal: AbortSignal, page: number) => send<HistoryPage<CareNotification>>("/notifications?page=" + page, { signal }),
    aiAlerts: (offset: number, signal: AbortSignal) => send<AiAlert[]>(`/ai-alerts?offset=${offset}`, { signal }),
    acknowledgeAiAlert: (id: string) => send<AiAlert>(`/ai-alerts/${encodeURIComponent(id)}/acknowledge`, { method: "POST" }),
    linkAiAlert: (id: string, profileId: string) => send<AiAlert>(`/ai-alerts/${encodeURIComponent(id)}/profile`,
      { method: "PUT", body: { profileId } }),
    checkAiAlert: (id: string, result: string) => send<AiAlert>(`/ai-alerts/${encodeURIComponent(id)}/check-result`,
      { method: "PUT", body: { result } }),
    poseFrame: (id: string, stream: StreamSession, mediaTimeMs: number, signal: AbortSignal) =>
      send<PoseFrame | undefined>(sessionsPath(id) + "/" + encodeURIComponent(stream.id) + "/pose?mediaTimeMs=" + Math.round(mediaTimeMs),
        { signal, streamToken: stream.streamToken }),
    unreadNotifications: (signal: AbortSignal) => send<HistoryPage<CareNotification>>("/notifications?unreadOnly=true&size=1", { signal }),
    markNotificationRead: (id: string) => send<CareNotification>("/notifications/" + encodeURIComponent(id) + "/read", { method: "PUT" }),
    cameras: (signal: AbortSignal) => send<Camera[]>("/cameras/viewable", { signal }),
    saveCamera: (body: CameraInput, id?: string) => send<Camera>(id ? cameraPath(id) : "/cameras", { method: id ? "PUT" : "POST", body }),
    deleteCamera: (id: string) => send<void>(cameraPath(id), { method: "DELETE" }),
    cameraStatus: (id: string, signal: AbortSignal) => send<CameraStatus>(cameraPath(id) + "/status", { signal }),
    checkCamera: (id: string) => send<CameraStatus>(cameraPath(id) + "/check-connection", { method: "POST" }),
    viewers: (id: string, signal: AbortSignal) => send<CameraViewer[]>(cameraPath(id) + "/viewers", { signal }),
    grantViewer: (id: string, email: string) => send<void>(cameraPath(id) + "/viewers", { method: "POST", body: { email } }),
    revokeViewer: (id: string, userId: string) => send<void>(viewerPath(id, userId), { method: "DELETE" }),
    faceTemplates: (signal: AbortSignal) => send<string[]>("/family/face-templates", { signal }),
    faceSettings: (profileId: string, signal: AbortSignal) =>
      send<{ enabled: boolean }>("/family/face-templates/" + encodeURIComponent(profileId) + "/settings", { signal }),
    setFaceEnabled: (profileId: string, enabled: boolean) =>
      send<{ enabled: boolean }>("/family/face-templates/" + encodeURIComponent(profileId) + "/settings", { method: "PUT", body: { enabled } }),
    saveFaceTemplate: (profileId: string, descriptors: number[][]) =>
      send<void>("/family/face-templates/" + encodeURIComponent(profileId), { method: "PUT", body: { descriptors, consent: true } }),
    deleteFaceTemplate: (profileId: string) =>
      send<void>("/family/face-templates/" + encodeURIComponent(profileId), { method: "DELETE" }),
    recognizeFaces: (cameraId: string, stream: StreamSession, descriptors: number[][], signal: AbortSignal) =>
      send<FaceMatch[]>(sessionsPath(cameraId) + "/" + encodeURIComponent(stream.id) + "/recognize", {
        method: "POST", body: { descriptors }, streamToken: stream.streamToken, signal,
      }),
    incidents: (id: string, page: number, signal: AbortSignal) => send<HistoryPage<Incident>>(incidentsPath(id) + "?page=" + page, { signal }),
    incident: (id: string, incidentId: string, signal: AbortSignal) => send<Incident>(incidentPath(id, incidentId), { signal }),
    acknowledgeIncident: (id: string, incidentId: string) => send<Incident>(incidentPath(id, incidentId) + "/acknowledge", { method: "POST" }),
    transitionIncident: (id: string, incidentId: string, body: IncidentTransition) =>
      send<Incident>(incidentPath(id, incidentId) + "/status", { method: "PUT", body }),
    incidentHistory: (id: string, incidentId: string, page: number, signal: AbortSignal) =>
      send<HistoryPage<IncidentEvent>>(incidentPath(id, incidentId) + "/history?page=" + page, { signal }),
    contacts: (id: string, signal: AbortSignal) => send<Contact[]>(contactsPath(id), { signal }),
    saveContact: (profileId: string, contact: ContactInput, id?: string) =>
      send<Contact>(contactsPath(profileId) + (id ? "/" + encodeURIComponent(id) : ""), {
        method: id ? "PUT" : "POST",
        body: contact,
      }),
    deleteContact: (profileId: string, id: string) =>
      send<void>(contactsPath(profileId) + "/" + encodeURIComponent(id), { method: "DELETE" }),
  };
}

export type Api = ReturnType<typeof createApi>;

export function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : "Yêu cầu thất bại.";
}
