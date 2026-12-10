import { useEffect, useRef } from "react";
import type { RefObject } from "react";
import type { Api, StreamSession } from "../../../app/api/api";
import { createPoseTracker, poseCandidates } from "./poseTracking";

const basicPoints = new Set([0, 11, 12, 13, 14, 15, 16, 23, 24, 25, 26, 27, 28]);
const bodyConnections = [
  [11, 12], [23, 24], [11, 23], [12, 24],
  [23, 25], [24, 26], [25, 27], [26, 28],
  [11, 13], [13, 15], [12, 14], [14, 16],
];
const detailConnections = [
  [0, 1], [1, 2], [2, 3], [3, 7], [0, 4], [4, 5], [5, 6], [6, 8], [9, 10],
  [15, 17], [15, 19], [15, 21], [17, 19],
  [16, 18], [16, 20], [16, 22], [18, 20],
  [27, 29], [29, 31], [27, 31], [28, 30], [30, 32], [28, 32],
];
const colors = ["#42ffb2", "#62dcfd", "#ffd56a", "#f5a8e9", "#ff9874", "#b8a7ff", "#e5ed78", "#f48dbe"];

export function PoseOverlay({ api, cameraId, stream, videoRef, playingDate, transport, detailed }: {
  api: Api; cameraId: string; stream: StreamSession; videoRef: RefObject<HTMLVideoElement | null>;
  playingDate: RefObject<(() => number | null) | null>;
  transport: "webrtc" | "hls";
  detailed: boolean;
}) {
  const ref = useRef<HTMLCanvasElement>(null);
  const detail = useRef(detailed);
  detail.current = detailed;
  useEffect(() => {
    const canvas = ref.current, video = videoRef.current;
    const paint = canvas?.getContext("2d");
    if (!canvas || !video || !paint) return;
    const overlay = canvas, player = video, context = paint;
    const controller = new AbortController();
    let tracker = createPoseTracker();
    let pending = false, videoCallback: number | undefined, animation: number | undefined;
    let revision = 0, lastServerFrame: number | undefined;
    let localDetector: Awaited<ReturnType<typeof import("./livePose")["createLivePose"]>> | undefined;
    let nextAnalysis = 0;
    function clear() {
      context.resetTransform();
      context.clearRect(0, 0, overlay.width, overlay.height);
    }

    function reset() {
      revision++;
      lastServerFrame = undefined;
      tracker.reset();
      if (animation !== undefined) window.cancelAnimationFrame(animation);
      animation = undefined;
      clear();
    }

    function canDraw() {
      return !player.paused && !player.seeking && player.readyState >= 2 && !document.hidden
        && document.fullscreenElement !== player && player.videoWidth > 0;
    }

    async function draw() {
      if (pending) return;
      const target = playingDate.current?.();
      if (!target || !canDraw()) { reset(); return; }
      const requestRevision = revision;
      pending = true;
      try {
        const frame = await api.poseFrame(cameraId, stream, target, controller.signal);
        if (controller.signal.aborted || requestRevision !== revision) return;
        const current = playingDate.current?.();
        if (!current || !canDraw()) { reset(); return; }
        if (!frame || Math.abs(frame.mediaTimeMs - current) > 600 || frame.mediaTimeMs === lastServerFrame) return;
        lastServerFrame = frame.mediaTimeMs;
        const aspect = player.videoWidth / player.videoHeight;
        update(poseCandidates(frame.poses, aspect), aspect);
      } catch {
        if (!controller.signal.aborted && requestRevision === revision) reset();
      } finally { pending = false; }
    }

    function update(poses: ReturnType<typeof poseCandidates>, aspect: number) {
      tracker.update(poses, aspect, performance.now());
      if (animation === undefined) animation = window.requestAnimationFrame(animate);
    }

    function animate(now: number) {
      animation = undefined;
      if (!canDraw()) { reset(); return; }
      const poses = tracker.sample(now);
      if (!poses.length) { clear(); return; }
      render(poses);
      animation = window.requestAnimationFrame(animate);
    }

    function render(poses: ReturnType<typeof tracker.sample>) {
      const width = player.clientWidth, height = player.clientHeight;
      const scale = Math.min(width / player.videoWidth, height / player.videoHeight);
      const pictureWidth = player.videoWidth * scale, pictureHeight = player.videoHeight * scale;
      const left = (width - pictureWidth) / 2, top = (height - pictureHeight) / 2;
      const dpr = window.devicePixelRatio || 1;
      const pixelWidth = Math.round(width * dpr), pixelHeight = Math.round(height * dpr);
      if (overlay.width !== pixelWidth) overlay.width = pixelWidth;
      if (overlay.height !== pixelHeight) overlay.height = pixelHeight;
      clear();
      context.setTransform(dpr, 0, 0, dpr, 0, 0);
      poses.forEach(({ points, color }) => {
        const landmarks = new Map(points.filter(point => detail.current || basicPoints.has(point.index))
          .map(point => [point.index, { x: left + point.x * pictureWidth, y: top + point.y * pictureHeight }]));
        context.strokeStyle = context.fillStyle = colors[color % colors.length];
        function connect(connections: number[][], width: number) {
          context.lineWidth = width;
          context.beginPath();
          for (const [from, to] of connections) {
            const a = landmarks.get(from), b = landmarks.get(to);
            if (a && b) { context.moveTo(a.x, a.y); context.lineTo(b.x, b.y); }
          }
          context.stroke();
        }
        if (detail.current) connect(detailConnections, 1.25);
        connect(bodyConnections, 2.5);
        const head = landmarks.get(0);
        const leftShoulder = landmarks.get(11), rightShoulder = landmarks.get(12);
        const neck = leftShoulder && rightShoulder
          ? { x: (leftShoulder.x + rightShoulder.x) / 2, y: (leftShoulder.y + rightShoulder.y) / 2 }
          : leftShoulder ?? rightShoulder;
        if (head && neck) {
          context.beginPath(); context.moveTo(neck.x, neck.y); context.lineTo(head.x, head.y); context.stroke();
        }
        for (const [jointIndex, point] of landmarks.entries()) {
          context.beginPath();
          context.arc(point.x, point.y, basicPoints.has(jointIndex) ? 3 : 1.75, 0, Math.PI * 2);
          context.fill();
        }
      });
    }

    const resize = new ResizeObserver(clear);
    resize.observe(video);
    for (const event of ["seeking", "pause", "waiting", "emptied", "resize"]) video.addEventListener(event, reset, { signal: controller.signal });
    document.addEventListener("fullscreenchange", clear, { signal: controller.signal });
    document.addEventListener("visibilitychange", reset, { signal: controller.signal });
    let interval: number | undefined;
    function startHlsOverlay() {
      reset();
      if (transport !== "hls" || controller.signal.aborted) return;
      tracker = createPoseTracker(320);
      interval = window.setInterval(() => void draw(), 200);
      void draw();
    }
    function analyze(now: number) {
      if (controller.signal.aborted) return;
      if (localDetector && now >= nextAnalysis && canDraw()) {
        try {
          update(localDetector.detect(player), player.videoWidth / player.videoHeight);
          nextAnalysis = Math.max(now + 65, performance.now() + 24);
        } catch {
          localDetector.close();
          localDetector = undefined;
          startHlsOverlay();
          return;
        }
      }
      videoCallback = player.requestVideoFrameCallback(analyze);
    }
    if (typeof video.requestVideoFrameCallback === "function") {
      void Promise.all([import("./livePose"), api.poseModel(cameraId, stream, controller.signal)])
        .then(async ([module, model]) => {
          if (controller.signal.aborted) return;
          const detector = await module.createLivePose(model);
          if (controller.signal.aborted) { detector.close(); return; }
          localDetector = detector;
          videoCallback = video.requestVideoFrameCallback(analyze);
        }).catch(startHlsOverlay);
    } else {
      startHlsOverlay();
    }
    return () => {
      controller.abort();
      resize.disconnect();
      if (videoCallback !== undefined) video.cancelVideoFrameCallback(videoCallback);
      localDetector?.close();
      window.clearInterval(interval);
      reset();
    };
  }, [api, cameraId, stream, videoRef, playingDate, transport]);
  return <canvas ref={ref} className="pose-overlay" aria-hidden="true" />;
}

