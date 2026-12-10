import { useEffect, useState } from "react";
import type { RefObject } from "react";
import type { Api, StreamSession } from "../../app/api/api";
import type { FaceBox } from "./faceModel";

type Box = FaceBox;
export type LabeledFace = { box: Box; name: string | null };
type FaceObservation = { box: Box; profileId: string | null; fullName: string | null };

function overlaps(a: Box, b: Box) {
  const width = Math.min(a.x + a.width, b.x + b.width) - Math.max(a.x, b.x);
  const height = Math.min(a.y + a.height, b.y + b.height) - Math.max(a.y, b.y);
  if (width <= 0 || height <= 0) return false;
  const intersection = width * height;
  return intersection / (a.width * a.height + b.width * b.height - intersection) >= 0.25;
}

function confirmFaces(previous: FaceObservation[], current: FaceObservation[]): LabeledFace[] {
  return current.map(face => {
    const matches = previous.filter(prior => overlaps(face.box, prior.box));
    const prior = matches[0];
    const consistent = face.profileId && matches.length === 1 && prior.profileId === face.profileId
      && current.filter(candidate => overlaps(candidate.box, prior.box)).length === 1;
    return { box: face.box, name: consistent ? face.fullName : null };
  });
}

export function useFaceRecognition({ api, cameraId, stream, videoRef, active }: {
  api: Api; cameraId: string; stream?: StreamSession; videoRef: RefObject<HTMLVideoElement | null>; active: boolean;
}) {
  const [faces, setFaces] = useState<LabeledFace[]>([]);
  const [message, setMessage] = useState("");
  const [area, setArea] = useState<Box>();

  useEffect(() => {
    const video = videoRef.current;
    if (!active || !stream || !video) {
      setFaces([]);
      setMessage("");
      setArea(undefined);
      return;
    }
    const frame = document.createElement("canvas");
    const preview = document.createElement("canvas");
    const controller = new AbortController();
    let timer: number | undefined;
    let lastFrame = -1;
    let revision = 0;
    let previous: FaceObservation[] = [];
    let nextSmallSearch = 0;
    setMessage("Đang tải mô hình nhận diện…");

    function measure() {
      if (!video?.videoWidth || !video.videoHeight) return;
      const scale = Math.min(video.clientWidth / video.videoWidth, video.clientHeight / video.videoHeight);
      const width = video.videoWidth * scale;
      const height = video.videoHeight * scale;
      setArea({ x: (video.clientWidth - width) / 2, y: (video.clientHeight - height) / 2, width, height });
    }

    const observer = new ResizeObserver(measure);
    observer.observe(video);
    video.addEventListener("resize", measure, { signal: controller.signal });
    measure();

    function reset() {
      revision++;
      lastFrame = -1;
      previous = [];
      setFaces([]);
    }

    for (const event of ["pause", "seeking", "emptied"]) video.addEventListener(event, reset, { signal: controller.signal });
    document.addEventListener("visibilitychange", reset, { signal: controller.signal });

    async function scan(model: typeof import("./faceModel")) {
      const started = performance.now();
      try {
        if (!video || !stream || controller.signal.aborted) return;
        if (!video.paused && !video.seeking && !document.hidden
          && video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA && video.videoWidth && video.currentTime !== lastFrame) {
          const frameRevision = revision;
          lastFrame = video.currentTime;
          model.snapshotFrame(frame, video, video.videoWidth, video.videoHeight);
          const searchSmallFaces = started >= nextSmallSearch;
          if (searchSmallFaces) nextSmallSearch = started + 1500;
          const detected = await model.detectLiveFaces(frame, preview, controller.signal, searchSmallFaces);
          const readable = detected.flatMap(face => face.descriptor ? [face.descriptor] : []);
          const matches = readable.length ? await api.recognizeFaces(cameraId, stream,
            readable, controller.signal) : [];
          if (controller.signal.aborted) return;
          if (frameRevision === revision && !video.paused && !video.seeking) {
            let matchIndex = 0;
            const current = detected.map(({ box, descriptor }) => {
              const match = descriptor ? matches[matchIndex++] : undefined;
              return { box, profileId: match?.profileId ?? null, fullName: match?.fullName ?? null };
            });
            setFaces(confirmFaces(previous, current));
            previous = current;
            setMessage("");
          }
        }
        timer = window.setTimeout(() => void scan(model), Math.max(100, 650 - (performance.now() - started)));
      } catch {
        if (controller.signal.aborted) return;
        reset();
        setMessage("Nhận diện tạm gián đoạn.");
        timer = window.setTimeout(() => void scan(model), 4_000);
      }
    }

    void import("./faceModel").then((model) => {
      if (!controller.signal.aborted) void scan(model);
    }).catch(() => {
      if (!controller.signal.aborted) setMessage("Không tải được mô hình nhận diện.");
    });
    return () => {
      controller.abort();
      window.clearTimeout(timer);
      observer.disconnect();
      frame.width = frame.height = preview.width = preview.height = 0;
    };
  }, [active, api, cameraId, stream, videoRef]);

  return { faces, message, area };
}

export function FaceOverlay({ faces, message, area, compact }: {
  faces: LabeledFace[]; message: string; area?: Box; compact: boolean;
}) {
  return <>
    {compact && message && <p className="face-video-message" role="status">{message}</p>}
    {area && <div className="face-overlay" aria-hidden={!compact} style={{ left: area.x, top: area.y, width: area.width, height: area.height }}>
      {faces.map(({ box, name }, index) => <div className="face-box" key={index} style={{
        left: `${box.x * 100}%`, top: `${box.y * 100}%`, width: `${box.width * 100}%`, height: `${box.height * 100}%`,
      }}><span>{name ?? "Chưa nhận diện được"}</span></div>)}
    </div>}
  </>;
}

export function FaceSummary({ faces, message }: { faces: LabeledFace[]; message: string }) {
  const names = faces.flatMap(({ name }) => name ? [name] : []);
  const unknownCount = faces.length - names.length;
  const status = message || (faces.length === 0 ? "Chưa thấy khuôn mặt." : "");

  return <div className="face-summary" role="status">
    <strong>Trong khung hình</strong>
    {status ? <p className="field-note">{status}</p> : <ul className="face-summary-results">
      {names.map((name, index) => <li key={index} className="pill pill-good">{name}</li>)}
      {unknownCount > 0 && <li className="pill">{unknownCount} khuôn mặt chưa nhận diện được</li>}
    </ul>}
  </div>;
}
