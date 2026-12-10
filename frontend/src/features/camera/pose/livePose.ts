import { FilesetResolver, PoseLandmarker } from "@mediapipe/tasks-vision";
import simdLoader from "../../../../node_modules/@mediapipe/tasks-vision/wasm/vision_wasm_internal.js?url";
import simdWasm from "../../../../node_modules/@mediapipe/tasks-vision/wasm/vision_wasm_internal.wasm?url";
import basicLoader from "../../../../node_modules/@mediapipe/tasks-vision/wasm/vision_wasm_nosimd_internal.js?url";
import basicWasm from "../../../../node_modules/@mediapipe/tasks-vision/wasm/vision_wasm_nosimd_internal.wasm?url";
import { poseCandidates } from "./poseTracking";

const upperAnchors = new Set([0, 11, 12, 13, 14, 15, 16]);

export async function createLivePose(model: Blob) {
  const simd = await FilesetResolver.isSimdSupported();
  const landmarker = await PoseLandmarker.createFromOptions({
    wasmLoaderPath: simd ? simdLoader : basicLoader,
    wasmBinaryPath: simd ? simdWasm : basicWasm,
  }, {
    baseOptions: { modelAssetBuffer: new Uint8Array(await model.arrayBuffer()), delegate: "CPU" },
    runningMode: "IMAGE",
    numPoses: 4,
  });
  const frame = document.createElement("canvas");
  const context = frame.getContext("2d");
  if (!context) {
    landmarker.close();
    throw new Error("Không tạo được vùng xử lý tư thế.");
  }

  function detect(video: HTMLVideoElement, padded: boolean) {
    const scale = Math.min(1, 512 / Math.max(video.videoWidth, video.videoHeight));
    const width = Math.round(video.videoWidth * scale);
    const height = Math.round(video.videoHeight * scale);
    const paddedHeight = padded ? Math.round(height * 1.5) : height;
    if (frame.width !== width) frame.width = width;
    if (frame.height !== paddedHeight) frame.height = paddedHeight;
    if (!context) return [];
    context.clearRect(0, 0, width, paddedHeight);
    context.drawImage(video, 0, 0, width, height);
    const poses = landmarker.detect(frame).landmarks.map(landmarks => {
      const points = landmarks.flatMap(({ x, y, visibility }, index) => {
        if (padded && index >= 23) return [];
        const screenY = y * paddedHeight / height;
        if (visibility < (upperAnchors.has(index) ? 0.30 : 0.48) || x < 0 || x > 1 || screenY < 0 || screenY > 1) return [];
        return [{ index, x, y: screenY, visibility }];
      });
      return { points };
    });
    return poseCandidates(poses, width / height);
  }

  let padded = false;
  let nextProbe = 0;
  return {
    detect(video: HTMLVideoElement) {
      const now = performance.now();
      if (padded && now < nextProbe) return detect(video, true);
      const regular = detect(video, false);
      if (regular.length) { padded = false; return regular; }
      if (now < nextProbe) return regular;
      const partial = detect(video, true);
      padded = partial.length > 0;
      nextProbe = now + (padded ? 450 : 150);
      return partial;
    },
    close: () => landmarker.close(),
  };
}
