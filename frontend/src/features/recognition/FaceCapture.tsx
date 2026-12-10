import { useEffect, useRef, useState } from "react";
import type { FaceBox } from "./faceModel";
import "./face-capture.css";

type CapturePose = "front" | "left" | "right";
type CaptureSample = { descriptor: number[]; preview: string };
type CameraState = "opening" | "ready" | "failed";

const poses: CapturePose[] = ["front", "left", "right"];
const directions = { front: "Nhìn thẳng", left: "Quay nhẹ sang trái", right: "Quay nhẹ sang phải" };
const emptySamples = () => Array<CaptureSample | undefined>(poses.length).fill(undefined);

function cameraError(cause: unknown) {
  if (cause instanceof DOMException) {
    if (cause.name === "NotAllowedError") return "Trình duyệt chưa cấp quyền camera. Hãy cấp quyền rồi thử lại.";
    if (cause.name === "NotFoundError") return "Không tìm thấy camera trên thiết bị này.";
    if (cause.name === "NotReadableError") return "Không mở được camera. Hãy đóng ứng dụng khác đang sử dụng camera rồi thử lại.";
  }
  return cause instanceof Error ? cause.message : "Không mở được camera.";
}

function distance(left: number[], right: number[]) {
  return Math.sqrt(left.reduce((sum, value, index) => sum + (value - right[index]) ** 2, 0));
}

function inspectFace(frame: HTMLCanvasElement, crop: HTMLCanvasElement, box: FaceBox) {
  const edge = Math.min(frame.width, frame.height);
  const size = Math.min(box.width, box.height);
  if (size < Math.max(74, edge * 0.22)) return "Đưa mặt lại gần camera.";
  if (size > edge * 0.73 || box.x < 0 || box.y < 0 || box.x + box.width > frame.width || box.y + box.height > frame.height)
    return "Lùi nhẹ để thấy trọn khuôn mặt.";
  if (Math.abs((box.x + box.width / 2) / frame.width - 0.5) > 0.20
    || Math.abs((box.y + box.height / 2) / frame.height - 0.5) > 0.22)
    return "Đưa khuôn mặt vào giữa khung.";

  const context = crop.getContext("2d", { willReadFrequently: true });
  if (!context) throw new Error("Trình duyệt chưa hỗ trợ xử lý ảnh.");
  context.drawImage(frame, box.x, box.y, box.width, box.height, 0, 0, crop.width, crop.height);
  const { data } = context.getImageData(0, 0, crop.width, crop.height);
  const luminance = new Float32Array(data.length / 4);
  let total = 0;
  for (let index = 0; index < luminance.length; index++) {
    const offset = index * 4;
    luminance[index] = data[offset] * 0.2126 + data[offset + 1] * 0.7152 + data[offset + 2] * 0.0722;
    total += luminance[index];
  }
  const mean = total / luminance.length;
  if (mean < 45) return "Khuôn mặt hơi tối. Hãy hướng mặt về phía có ánh sáng.";
  if (mean > 225) return "Khuôn mặt quá sáng. Hãy tránh ánh sáng chiếu thẳng vào mặt.";
  let edges = 0;
  for (let y = 1; y < crop.height - 1; y++) {
    for (let x = 1; x < crop.width - 1; x++) {
      const index = y * crop.width + x;
      edges += Math.abs(4 * luminance[index] - luminance[index - 1] - luminance[index + 1]
        - luminance[index - crop.width] - luminance[index + crop.width]);
    }
  }
  return edges / ((crop.width - 2) * (crop.height - 2)) < 2.5 ? "Giữ yên một chút để hình rõ hơn." : "";
}

export function FaceCapture({ busy, cancel, save }: {
  busy: boolean; cancel: () => void; save: (descriptors: number[][]) => Promise<boolean>;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  const video = useRef<HTMLVideoElement>(null);
  const [frontalOnly, setFrontalOnly] = useState(false);
  const [samples, setSamples] = useState(emptySamples);
  const [retake, setRetake] = useState<number>();
  const [attempt, setAttempt] = useState(0);
  const [camera, setCamera] = useState<CameraState>("opening");
  const [error, setError] = useState("");
  const [guidance, setGuidance] = useState("");
  const missing = samples.findIndex(sample => !sample);
  const index = retake ?? missing;
  const scanning = index >= 0;
  const pose = frontalOnly ? "front" : poses[index] ?? "front";
  const reference = samples.find((sample, sampleIndex) => sample && sampleIndex !== index);

  useEffect(() => { heading.current?.focus(); }, [scanning]);

  useEffect(() => {
    if (!scanning) return;
    const element = video.current;
    const controller = new AbortController();
    let stream: MediaStream | undefined;
    let removeListeners: (() => void) | undefined;
    const stopStream = () => stream?.getTracks().forEach(track => track.stop());
    setCamera("opening");
    setError("");

    async function open() {
      if (!window.isSecureContext) throw new Error("Hãy mở trang qua HTTPS hoặc localhost để sử dụng camera.");
      if (!navigator.mediaDevices?.getUserMedia || !element) throw new Error("Thiết bị này chưa hỗ trợ mở camera.");
      stream = await navigator.mediaDevices.getUserMedia({
        audio: false, video: { facingMode: { ideal: "user" }, width: { ideal: 1280 }, height: { ideal: 720 } },
      });
      if (controller.signal.aborted) { stopStream(); return; }
      const tracks = stream.getVideoTracks();
      function disconnected() {
        if (controller.signal.aborted) return;
        setError("Camera đã ngắt kết nối. Hãy mở lại để tiếp tục quét.");
        setCamera("failed");
        stopStream();
        if (element) element.srcObject = null;
      }
      tracks.forEach(track => track.addEventListener("ended", disconnected));
      removeListeners = () => tracks.forEach(track => track.removeEventListener("ended", disconnected));
      element.srcObject = stream;
      await element.play();
      if (!controller.signal.aborted && tracks.some(track => track.readyState === "live")) setCamera("ready");
    }

    void open().catch(cause => {
      if (controller.signal.aborted) return;
      stopStream();
      if (element) element.srcObject = null;
      setCamera("failed");
      setError(cameraError(cause));
    });
    return () => {
      controller.abort();
      removeListeners?.();
      stopStream();
      if (element) element.srcObject = null;
    };
  }, [scanning, attempt]);

  useEffect(() => {
    const element = video.current;
    if (!scanning || camera !== "ready" || !element) return;
    const controller = new AbortController();
    const frame = document.createElement("canvas");
    const crop = document.createElement("canvas");
    crop.width = crop.height = 64;
    let timer: number | undefined;
    let previousTime = -1;
    let stableAt = 0;
    let candidate: number[] | undefined;
    setGuidance("Đang tải mô hình nhận diện…");

    function guide(text: string) {
      if (text !== "Giữ tư thế này…") candidate = undefined;
      setGuidance(text);
    }

    async function scan(model: typeof import("./faceModel")) {
      if (!element || controller.signal.aborted) return;
      if (!document.hidden && element.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA
        && element.videoWidth > 0 && element.currentTime !== previousTime) {
        previousTime = element.currentTime;
        model.drawFrame(frame, element, element.videoWidth, element.videoHeight);
        const faces = await model.detectFaces(frame, controller.signal, { inputSize: 416, scoreThreshold: 0.55 });
        if (faces.length === 0) guide("Chưa thấy khuôn mặt. Hãy nhìn vào camera.");
        else if (faces.length > 1) guide("Chỉ để một người xuất hiện trong khung.");
        else {
          const face = faces[0];
          const issue = inspectFace(frame, crop, face.box);
          const eyes = [face.landmarks.getLeftEye(), face.landmarks.getRightEye()].map(points => ({
            x: points.reduce((sum, point) => sum + point.x, 0) / points.length,
            y: points.reduce((sum, point) => sum + point.y, 0) / points.length,
          }));
          const span = Math.abs(eyes[1].x - eyes[0].x);
          const yaw = span > 0 ? (face.landmarks.getNose()[3].x - (eyes[0].x + eyes[1].x) / 2) / span : 0;
          const correct = pose === "front" ? Math.abs(yaw) < 0.20 : pose === "left" ? yaw > 0.15 : yaw < -0.15;
          const now = performance.now();
          if (issue) guide(issue);
          else if (span < 10 || Math.abs(eyes[0].y - eyes[1].y) > span * 0.3) guide("Giữ đầu thẳng, không nghiêng sang vai.");
          else if (Math.abs(yaw) > 0.65) guide("Quay nhẹ lại để camera thấy rõ hai mắt.");
          else if (!correct) guide(directions[pose] + ".");
          else if (reference && distance(reference.descriptor, face.descriptor) > 0.54)
            guide("Mẫu chưa khớp với bước trước. Giữ cùng một người và quay nhẹ hơn.");
          else if (!candidate || distance(candidate, face.descriptor) > 0.42) {
            candidate = face.descriptor;
            stableAt = now;
            guide("Giữ tư thế này…");
          } else if (now - stableAt >= 260) {
            const sample = { descriptor: face.descriptor, preview: crop.toDataURL("image/jpeg", 0.85) };
            setSamples(current => current.map((item, sampleIndex) => sampleIndex === index ? sample : item));
            setRetake(undefined);
            return;
          }
        }
      }
      timer = window.setTimeout(() => void scan(model).catch(fail), 140);
    }

    function fail(cause: unknown) {
      if (controller.signal.aborted) return;
      setCamera("failed");
      setError(cameraError(cause));
      if (element?.srcObject instanceof MediaStream) element.srcObject.getTracks().forEach(track => track.stop());
      if (element) element.srcObject = null;
    }

    void import("./faceModel").then(scan).catch(fail);
    return () => {
      controller.abort();
      window.clearTimeout(timer);
      frame.width = frame.height = crop.width = crop.height = 0;
    };
  }, [scanning, camera, index, pose, reference]);

  function chooseFrontalOnly() {
    setFrontalOnly(true);
    setRetake(undefined);
    setSamples(current => [current[0], undefined, undefined]);
  }

  return <div className="face-capture">
    <div className="face-capture-heading">
      <h3 ref={heading} tabIndex={-1}>{scanning ? "Quét khuôn mặt" : "Kiểm tra mẫu trước khi lưu"}</h3>
      <button type="button" className="button button-plain" disabled={busy} onClick={cancel}>Hủy quét</button>
    </div>
    {scanning ? <>
      <ol className="face-capture-steps" aria-label="Tiến độ quét">
        {poses.map((step, stepIndex) => <li key={step} aria-current={index === stepIndex ? "step" : undefined}
          data-complete={Boolean(samples[stepIndex])}>
          {frontalOnly ? "Chính diện " + (stepIndex + 1) : directions[step]}
          {Boolean(samples[stepIndex]) && index !== stepIndex && <span className="face-capture-check" aria-label="Đã lấy mẫu">✓</span>}
        </li>)}
      </ol>
      <div className="face-capture-stage">
        <video ref={video} muted playsInline autoPlay aria-label="Hình ảnh từ camera đăng ký" />
        {camera === "ready" && <div className="face-capture-guide" aria-hidden="true" />}
      </div>
      <p className="face-capture-instruction" role="status">
        {camera === "opening" ? "Đang mở camera…" : camera === "ready" ? guidance || directions[pose] : "Camera đăng ký đang dừng."}
      </p>
      {error && <p className="inline-error" role="alert">{error}</p>}
      <div className="record-actions">
        {camera === "failed" && <button type="button" className="outline-button" onClick={() => setAttempt(value => value + 1)}>Thử lại camera</button>}
        {!frontalOnly && <button type="button" className="button button-plain" onClick={chooseFrontalOnly}>Tôi khó xoay đầu</button>}
      </div>
    </> : <>
      <div className="face-capture-samples">
        {samples.map((sample, stepIndex) => sample && <div key={poses[stepIndex]}>
          <img src={sample.preview} alt={frontalOnly ? "Mẫu chính diện " + (stepIndex + 1) : directions[poses[stepIndex]]} />
          <button type="button" className="button button-plain" disabled={busy}
            onClick={() => setRetake(stepIndex)}>
            Quét lại {frontalOnly ? "mẫu " + (stepIndex + 1) : ["chính diện", "góc trái", "góc phải"][stepIndex]}
          </button>
        </div>)}
      </div>
      <button type="button" className="primary-button" disabled={busy}
        onClick={() => void save(samples.flatMap(sample => sample ? [sample.descriptor] : []))}>
        {busy ? "Đang lưu…" : "Lưu mẫu nhận diện"}
      </button>
    </>}
  </div>;
}
