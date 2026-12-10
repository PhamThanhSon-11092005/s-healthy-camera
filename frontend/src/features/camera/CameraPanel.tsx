import { useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import type HlsPlayer from "hls.js";
import { ApiError, errorMessage } from "../../app/api/api";
import type { Api, Camera, CameraStatus, StreamSession } from "../../app/api/api";
import { receiveCamera } from "./cameraWebRtc";
import { Icon } from "../../shared/ui/DesignIcons";
import { FaceOverlay, FaceSummary, useFaceRecognition } from "../recognition/FaceRecognition";
import { PoseOverlay } from "./pose/PoseOverlay";
import { LoadError } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";

type Playback = "idle" | "connecting" | "live" | "waiting" | "paused" | "offline" | "ended";

const playbackLabels: Record<Playback, string> = {
  idle: "Chưa mở phiên xem",
  connecting: "Đang kết nối",
  live: "Đang phát trực tiếp",
  waiting: "Đang chờ hình ảnh",
  paused: "Đã tạm dừng",
  offline: "Mất hình ảnh",
  ended: "Phiên xem đã kết thúc",
};

const sourceLabels: Record<CameraStatus["state"], string> = {
  NOT_CONNECTED: "Chưa kiểm tra",
  CONNECTING: "Đang kết nối",
  ONLINE: "Đã nhận luồng",
  OFFLINE: "Mất kết nối camera",
  ERROR: "Lỗi dịch vụ video",
  DISABLED: "Camera đã tắt",
};

export function CameraPanel({ api, token, camera, owner, compact, autoPreview, startRequest, openCamera, playbackChanged, children }: {
  api: Api;
  token: string;
  camera: Camera;
  owner: boolean;
  compact: boolean;
  autoPreview: boolean;
  startRequest?: number;
  openCamera: () => void;
  playbackChanged: (id: string, playing: boolean) => void;
  children?: ReactNode;
}) {
  const [active, setActive] = useState<boolean>();
  const [attempt, setAttempt] = useState(0);
  const [playback, setPlayback] = useState<Playback>("idle");
  const [message, setMessage] = useState("");
  const [checking, setChecking] = useState(false);
  const [checkError, setCheckError] = useState("");
  const [recognitionSession, setRecognitionSession] = useState<StreamSession>();
  const [transport, setTransport] = useState<"webrtc" | "hls">("hls");
  const [detailedPose, setDetailedPose] = useState(false);
  const videoRef = useRef<HTMLVideoElement>(null);
  const stageRef = useRef<HTMLDivElement>(null);
  const playingDate = useRef<(() => number | null) | null>(null);
  const priorClose = useRef<Promise<void>>(Promise.resolve());
  const playbackChangedRef = useRef(playbackChanged);
  playbackChangedRef.current = playbackChanged;
  const status = useResource((signal) => api.cameraStatus(camera.id, signal), [api, camera.id], 12_000);
  const accessDenied = status.status === 403 || status.status === 404;
  const source = status.error ? undefined : status.data;
  const enabled = camera.enabled && source?.state !== "DISABLED";
  const viewing = active === true && enabled && !accessDenied;

  useEffect(() => {
    if (autoPreview && camera.enabled) setActive((current) => current ?? true);
  }, [autoPreview, camera.enabled]);

  useEffect(() => {
    if (startRequest !== undefined && camera.enabled) setActive(true);
  }, [startRequest, camera.enabled]);

  useEffect(() => {
    if (!accessDenied) return;
    setActive(false);
    setPlayback("ended");
    setMessage("Camera hoặc quyền xem đã thay đổi.");
    playbackChangedRef.current(camera.id, false);
  }, [accessDenied, camera.id]);

  useEffect(() => {
    const video = videoRef.current;
    if (!viewing || !video) return;
    let disposed = false;
    let leavingPage = false;
    let renewing = false;
    let resumeOnVisible = false;
    let stream: StreamSession | undefined;
    let closing: Promise<void> | undefined;
    let expiresAt: number | undefined;
    let hls: HlsPlayer | undefined;
    let reloadHls: (() => void) | undefined;
    let sourceAvailable: (() => Promise<boolean>) | undefined;
    let watchdog: number | undefined;
    let networkRetry: number | undefined;
    let networkRecoveryStarted: number | undefined;
    let expiration: number | undefined;
    let frameCallback: number | undefined;
    let recoveringMedia = false;
    let closePeer: (() => void) | undefined;
    let peerWatchdog: number | undefined;
    const events = new AbortController();
    const previous = priorClose.current;

    setPlayback("connecting");
    setMessage("");
    setRecognitionSession(undefined);

    function finish(state: Playback, detail: string) {
      if (disposed || leavingPage || renewing) return;
      setPlayback(state);
      setMessage(detail);
      setActive(false);
      playbackChangedRef.current(camera.id, false);
    }

    function restart() {
      if (disposed || renewing) return;
      renewing = true;
      setAttempt((value) => value + 1);
    }

    function expectFrames() {
      if (watchdog !== undefined || document.hidden) return;
      watchdog = window.setTimeout(() => {
        watchdog = undefined;
        if (!document.hidden) finish("offline", "Không nhận được hình ảnh. Hãy kiểm tra camera rồi mở lại phiên xem.");
      }, 24_000);
    }

    function playVideo() {
      if (!video || disposed || leavingPage || renewing) return;
      void video.play().catch(() => {
        if (disposed || leavingPage || renewing || networkRecoveryStarted !== undefined) return;
        window.clearTimeout(watchdog);
        watchdog = undefined;
        setPlayback("paused");
        setMessage("Bấm Phát trên video để xem.");
      });
    }

    function showLive() {
      if (disposed || leavingPage || renewing || !video || video.paused || !video.videoWidth) return;
      window.clearTimeout(watchdog);
      watchdog = undefined;
      window.clearTimeout(networkRetry);
      window.clearTimeout(peerWatchdog);
      networkRetry = undefined;
      networkRecoveryStarted = undefined;
      setPlayback("live");
      setMessage("");
    }

    function onPlaying() {
      if (!video || frameCallback !== undefined) return;
      if (typeof video.requestVideoFrameCallback !== "function") {
        showLive();
        return;
      }
      frameCallback = video.requestVideoFrameCallback(() => {
        frameCallback = undefined;
        showLive();
      });
    }

    function onWaiting() {
      if (disposed || !video?.videoWidth || video.paused) return;
      setPlayback("waiting");
      expectFrames();
      if (closePeer && stream) {
        const issued = stream;
        window.clearTimeout(peerWatchdog);
        peerWatchdog = window.setTimeout(() => { if (!document.hidden) fallback(issued); }, 5000);
        return;
      }
      if (!document.hidden) retryNetwork(4_000);
    }

    function retryNetwork(delay: number) {
      if (networkRetry !== undefined || !sourceAvailable || !reloadHls) return;
      networkRecoveryStarted ??= Date.now();
      if (Date.now() - networkRecoveryStarted >= 24_000) {
        finish("offline", "Không thể tiếp tục phát. Hãy kiểm tra nguồn camera và thử lại.");
        return;
      }
      setPlayback("waiting");
      expectFrames();
      const probe = sourceAvailable;
      const scheduled = window.setTimeout(async () => {
        const available = await probe();
        if (networkRetry !== scheduled) return;
        networkRetry = undefined;
        if (disposed || leavingPage || renewing || networkRecoveryStarted === undefined) return;
        if (!available) {
          retryNetwork(1_000);
          return;
        }
        if (frameCallback !== undefined) {
          video?.cancelVideoFrameCallback(frameCallback);
          frameCallback = undefined;
        }
        // A restarted source can have a new HLS timeline. Recreate the decoder with the same session.
        reloadHls?.();
      }, delay);
      networkRetry = scheduled;
    }

    function onPause() {
      if (disposed || !video?.videoWidth || video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA) return;
      window.clearTimeout(watchdog);
      watchdog = undefined;
      window.clearTimeout(networkRetry);
      networkRetry = undefined;
      networkRecoveryStarted = undefined;
      setPlayback("paused");
    }

    video.addEventListener("playing", onPlaying, { signal: events.signal });
    video.addEventListener("waiting", onWaiting, { signal: events.signal });
    video.addEventListener("stalled", onWaiting, { signal: events.signal });
    video.addEventListener("pause", onPause, { signal: events.signal });
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) {
        resumeOnVisible = !video.paused;
        window.clearTimeout(watchdog);
        watchdog = undefined;
      } else if (expiresAt !== undefined && Date.now() >= expiresAt) {
        restart();
      } else if (resumeOnVisible && video.paused) {
        expectFrames();
        playVideo();
      } else if (!video.videoWidth || (!video.paused && video.readyState < HTMLMediaElement.HAVE_FUTURE_DATA)) {
        expectFrames();
      }
    }, { signal: events.signal });
    window.addEventListener("pagehide", () => {
      leavingPage = true;
      closePeer?.();
      closeSession();
    }, { signal: events.signal });
    window.addEventListener("pageshow", (event) => {
      if (event.persisted && leavingPage) restart();
    }, { signal: events.signal });

    expectFrames();
    function startFailed(error: unknown) {
      const gone = error instanceof ApiError && [401, 403, 404, 409, 410].includes(error.status);
      finish(gone ? "ended" : "offline", errorMessage(error));
    }

    function fallback(issued: StreamSession, error?: unknown) {
      if (!closePeer || disposed || leavingPage || renewing) return;
      const close = closePeer;
      closePeer = undefined;
      close();
      window.clearTimeout(peerWatchdog);
      void api.closeWebRtc(camera.id, issued).catch(() => {});
      if (error instanceof ApiError && [401, 403, 410].includes(error.status)) {
        startFailed(error);
        return;
      }
      setTransport("hls");
      setPlayback("connecting");
      void startHls(issued).catch(startFailed);
    }

    const startup = (async () => {
      try {
        await previous;
        if (disposed || leavingPage || renewing) return;
        const issued = await api.startStream(camera.id);
        stream = issued;
        if (disposed || leavingPage || renewing) return;
        setRecognitionSession(issued);
        expiresAt = Date.parse(issued.expiresAt);
        const expiresIn = expiresAt - Date.now();
        if (!Number.isFinite(expiresIn) || expiresIn <= 0) {
          finish("ended", "Không mở được phiên xem còn hiệu lực.");
          return;
        }
        expiration = window.setTimeout(restart, expiresIn);
        if (!compact && typeof RTCPeerConnection !== "undefined" && video) {
          try {
            setTransport("webrtc");
            closePeer = receiveCamera(video, (sdp, signal) => api.webRtcOffer(camera.id, issued, sdp, signal),
              playVideo, error => fallback(issued, error));
            peerWatchdog = window.setTimeout(() => fallback(issued), 8500);
            return;
          } catch {
            setTransport("hls");
          }
        }
        await startHls(issued);
      } catch (error) {
        startFailed(error);
      }
    })();

    async function startHls(issued: StreamSession) {
      setTransport("hls");
      const { default: Hls } = await import("hls.js/light");
      if (disposed || leavingPage || renewing || !video) return;
      if (!Hls.isSupported()) {
        finish("ended", "Trình duyệt này chưa hỗ trợ phát video có xác thực.");
        return;
      }
      const playlist = api.streamUrl(camera.id, issued, issued.playlist);
      sourceAvailable = async () => {
        try {
          const response = await fetch(playlist.href, {
            headers: {Authorization: "Bearer " + token, "X-Stream-Token": issued.streamToken},
            signal: AbortSignal.any([events.signal, AbortSignal.timeout(5_000)]),
          });
          if (response.status === 401) api.expire();
          if (response.status === 410 && expiresAt !== undefined && Date.now() >= expiresAt) restart();
          else if ([401, 403, 404, 409, 410].includes(response.status)) {
            finish("ended", "Phiên xem hết hạn hoặc quyền camera đã thay đổi.");
            networkRecoveryStarted = undefined;
          }
          return response.ok;
        } catch {
          return false;
        }
      };
      const createPlayer = () => {
        hls?.destroy();
        const player = new Hls({
          lowLatencyMode: false,
          capLevelToPlayerSize: true,
          maxBufferLength: 8,
          backBufferLength: 4,
          xhrSetup(xhr, url) {
            const safeUrl = api.streamUrl(camera.id, issued, url);
            if (xhr.readyState === XMLHttpRequest.UNSENT) xhr.open("GET", safeUrl.href, true);
            xhr.setRequestHeader("Authorization", "Bearer " + token);
            xhr.setRequestHeader("X-Stream-Token", issued.streamToken);
          },
        });
        hls = player;
        player.on(Hls.Events.MANIFEST_PARSED, playVideo);
        player.on(Hls.Events.ERROR, (_event, data) => {
          if (disposed || leavingPage || renewing || hls !== player) return;
          const code = data.response?.code;
          if (code === 401) api.expire();
          if (code === 410 && expiresAt !== undefined && Date.now() >= expiresAt) {
            restart();
          } else if (code === 401 || code === 403 || code === 404 || code === 409 || code === 410) {
            finish("ended", "Phiên xem hết hạn hoặc quyền camera đã thay đổi.");
          } else if (data.type === Hls.ErrorTypes.NETWORK_ERROR && (code === 502 || code === 503 || data.fatal)) {
            retryNetwork(1_000);
          } else if (data.fatal && data.type === Hls.ErrorTypes.MEDIA_ERROR && !recoveringMedia) {
            recoveringMedia = true;
            onWaiting();
            player.recoverMediaError();
          } else if (data.fatal) {
            finish("offline", "Không thể tiếp tục phát. Hãy kiểm tra nguồn camera và thử lại.");
          }
        });
        player.loadSource(playlist.href);
        player.attachMedia(video);
      };
      playingDate.current = () => hls?.playingDate?.getTime() ?? null;
      reloadHls = createPlayer;
      createPlayer();
    }

    function closeSession() {
      const stop = () => stream ? api.stopStream(stream.id).catch(() => {}) : Promise.resolve();
      closing ??= stream ? stop() : startup.then(stop);
      priorClose.current = closing;
    }

    return () => {
      disposed = true;
      playingDate.current = null;
      events.abort();
      window.clearTimeout(watchdog);
      window.clearTimeout(networkRetry);
      window.clearTimeout(expiration);
      window.clearTimeout(peerWatchdog);
      closePeer?.();
      if (frameCallback !== undefined) video.cancelVideoFrameCallback(frameCallback);
      hls?.destroy();
      video.pause();
      video.removeAttribute("src");
      video.load();
      closeSession();
    };
  }, [viewing, attempt, api, camera.id, token, compact]);

  async function checkSource() {
    setChecking(true);
    setCheckError("");
    try {
      const checked = await api.checkCamera(camera.id);
      status.update(() => checked);
    } catch (error) {
      setCheckError(errorMessage(error));
      if (error instanceof ApiError && [403, 404].includes(error.status)) {
        setActive(false);
        setPlayback("ended");
        setMessage("Camera hoặc quyền xem đã thay đổi.");
        status.refresh();
      }
    } finally {
      setChecking(false);
    }
  }

  const live = playback === "live";
  const showVideo = viewing && ["live", "waiting", "paused"].includes(playback);
  const recognitionActive = !compact && showVideo && live && !!recognitionSession;
  const faceRecognition = useFaceRecognition({
    api,
    cameraId: camera.id,
    stream: recognitionSession,
    videoRef,
    active: recognitionActive,
  });
  const playbackActions = <div className="record-actions camera-playback-actions" role="group" aria-label="Điều khiển camera">
    {message && <p className="field-note" role="status">{message}</p>}
    {compact && <button className="outline-button" onClick={openCamera}>Mở camera</button>}
    {(viewing || (startRequest !== undefined && playback !== "idle")) && (
      <button className="outline-button" onClick={() => {
        playbackChanged(camera.id, false);
        setActive(false);
        setPlayback("idle");
        setMessage("");
      }}>Dừng xem</button>
    )}
    {!viewing && (
      <button className="primary-button" disabled={!enabled || accessDenied} onClick={() => {
        playbackChanged(camera.id, true);
        setActive(true);
      }}>Xem trực tiếp</button>
    )}
    {!compact && showVideo && typeof document.documentElement.requestFullscreen === "function" &&
      <button className="outline-button" onClick={() => void stageRef.current?.requestFullscreen().catch(() => {
        setMessage("Không thể mở khung camera toàn màn hình.");
      })}>Toàn màn hình với điểm cơ thể</button>}
    {!compact && showVideo && <label className="checkbox-field">
      <input type="checkbox" checked={detailedPose} onChange={event => setDetailedPose(event.target.checked)} />
      Điểm cơ thể chi tiết
    </label>}
  </div>;

  return (
    <>
      <section className="panel camera-panel" aria-label="Trình xem camera">
        <div className="panel-title">
          <h2>{camera.name}</h2>
          <span role="status" className={"pill" + (live ? " pill-good" : playback === "offline" ? " pill-warn" : "")}>
            {live && <span className="status-dot" />}
            {enabled ? playbackLabels[playback] : "Camera đã tắt"}
            {live && (transport === "webrtc" ? " · WebRTC" : " · HLS")}
          </span>
        </div>
        {!compact && playbackActions}
        <div className="camera-feed">
          <div className="video-stage" ref={stageRef}>
            <video ref={videoRef} className={viewing ? "video-visible" : ""} muted playsInline
              controls={showVideo} aria-label={"Video trực tiếp " + camera.name} />
            {recognitionActive && recognitionSession && <PoseOverlay api={api} cameraId={camera.id}
              stream={recognitionSession} videoRef={videoRef} playingDate={playingDate} transport={transport}
              detailed={detailedPose} />}
            {recognitionActive && <FaceOverlay faces={faceRecognition.faces} message={faceRecognition.message}
              area={faceRecognition.area} compact={compact} />}
            {!showVideo && (
              <div className="video-placeholder" aria-hidden="true">
                <Icon name="camera" size={28} />
                <span>{enabled ? playbackLabels[playback] : "Camera đã tắt"}</span>
              </div>
            )}
          </div>
          {recognitionActive && <FaceSummary faces={faceRecognition.faces} message={faceRecognition.message} />}
        </div>
        {compact && playbackActions}
      </section>
      {children}
      {!compact && <section className="panel" aria-label="Kết nối camera">
        <div className="panel-title">
          <h2>Kết nối camera</h2>
          {owner && <button className="outline-button" disabled={!enabled || checking || accessDenied} onClick={() => void checkSource()}>
            {checking ? "Đang kiểm tra…" : "Kiểm tra nguồn"}
          </button>}
        </div>
        <dl className="profile-details">
            <div>
              <dt>Trạng thái nguồn gần nhất</dt>
              <dd>{status.error ? "Không đọc được trạng thái" : source ? sourceLabels[source.state] : "Đang tải…"}</dd>
            </div>
            <div>
              <dt>Lần kiểm tra</dt>
              <dd>{source?.checkedAt ? formatDate(source.checkedAt) : "Chưa có dữ liệu"}</dd>
            </div>
        </dl>
        {status.error && <LoadError message={status.error} retry={status.refresh} />}
        {checkError && <p className="inline-error" role="alert">{checkError}</p>}
      </section>}
    </>
  );
}
