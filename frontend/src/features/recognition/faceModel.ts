import * as faceApi from "@vladmandic/face-api";
import detectorManifest from "@vladmandic/face-api/model/tiny_face_detector_model-weights_manifest.json?url";
import detectorWeights from "@vladmandic/face-api/model/tiny_face_detector_model.bin?url";
import landmarksManifest from "@vladmandic/face-api/model/face_landmark_68_tiny_model-weights_manifest.json?url";
import landmarksWeights from "@vladmandic/face-api/model/face_landmark_68_tiny_model.bin?url";
import recognitionManifest from "@vladmandic/face-api/model/face_recognition_model-weights_manifest.json?url";
import recognitionWeights from "@vladmandic/face-api/model/face_recognition_model.bin?url";

type WeightSpecs = Parameters<typeof faceApi.tf.io.decodeWeights>[1];
type Network = { isLoaded: boolean; loadFromWeightMap: (weights: ReturnType<typeof faceApi.tf.io.decodeWeights>) => void };

let ready: Promise<void> | undefined;

async function loadNetwork(network: Network, manifestUrl: string, weightsUrl: string) {
  if (network.isLoaded) return;
  const [manifest, weights] = await Promise.all([fetch(manifestUrl), fetch(weightsUrl)]);
  if (!manifest.ok || !weights.ok) throw new Error("Không tải được mô hình nhận diện.");
  const groups: { weights: WeightSpecs }[] = await manifest.json();
  const tensors = faceApi.tf.io.decodeWeights(await weights.arrayBuffer(), groups.flatMap((group) => group.weights));
  try {
    network.loadFromWeightMap(tensors);
  } catch (error) {
    Object.values(tensors).forEach((tensor) => tensor.dispose());
    throw error;
  }
}

export function loadFaceModel() {
  ready ??= (async () => {
    const tf = faceApi.tf as typeof faceApi.tf & { ready?: () => Promise<void> };
    await tf.ready?.();
    await loadNetwork(faceApi.nets.tinyFaceDetector, detectorManifest, detectorWeights);
    await loadNetwork(faceApi.nets.faceLandmark68TinyNet, landmarksManifest, landmarksWeights);
    await loadNetwork(faceApi.nets.faceRecognitionNet, recognitionManifest, recognitionWeights);
  })().catch((error) => {
    ready = undefined;
    throw error;
  });
  return ready;
}

export type DetectOptions = { inputSize?: number; scoreThreshold?: number };

function detectorOptions(options?: DetectOptions) {
  return new faceApi.TinyFaceDetectorOptions({
    inputSize: options?.inputSize ?? 512,
    scoreThreshold: options?.scoreThreshold ?? 0.45,
  });
}

export async function detectFaces(canvas: HTMLCanvasElement, signal?: AbortSignal, options?: DetectOptions) {
  await loadFaceModel();
  signal?.throwIfAborted();
  const faces = await faceApi.detectAllFaces(canvas, detectorOptions(options)).withFaceLandmarks(true).withFaceDescriptors();
  signal?.throwIfAborted();
  return faces.map(({ detection, landmarks, descriptor }) => ({
    box: detection.box,
    landmarks,
    descriptor: Array.from(descriptor),
  }));
}

export type FaceBox = { x: number; y: number; width: number; height: number };
export type LiveFace = { box: FaceBox; descriptor?: number[] };

export async function detectLiveFaces(
  frame: HTMLCanvasElement, preview: HTMLCanvasElement, signal?: AbortSignal, searchSmallFaces = true,
): Promise<LiveFace[]> {
  await loadFaceModel();
  signal?.throwIfAborted();
  drawFrame(preview, frame, frame.width, frame.height);
  const inputSize = Math.min(640, Math.max(512, Math.ceil(Math.max(preview.width, preview.height) / 32) * 32));
  let found = await faceApi.detectAllFaces(preview, detectorOptions({ inputSize }));
  signal?.throwIfAborted();
  if (searchSmallFaces && !found.some(({ box }) => Math.min(box.width, box.height) >= 26) && frame.width > preview.width) {
    // Keep more source detail in a second pass only when the full-frame preview lacks a usable face.
    found = await faceApi.detectAllFaces(frame, detectorOptions({ inputSize: 768 }));
    signal?.throwIfAborted();
  }
  const detections = found.sort((a, b) => b.box.area - a.box.area).slice(0, 8)
    .map(detection => detection.forSize(frame.width, frame.height));
  const readable = detections.filter(({ box }) => Math.min(box.width, box.height) >= 26
    && box.x >= 0 && box.y >= 0 && box.right <= frame.width && box.bottom <= frame.height);
  const landmarks = new faceApi.DetectAllFaceLandmarksTask(
    Promise.resolve(readable.map(detection => ({ detection }))), frame, true,
  );
  const described = readable.length ? await landmarks.withFaceDescriptors() : [];
  signal?.throwIfAborted();
  const descriptors = new Map(described.map(({ detection, descriptor }) => [detection, Array.from(descriptor)]));
  return detections.map(detection => {
    const { x, y, width, height } = detection.box;
    return { box: { x: x / frame.width, y: y / frame.height, width: width / frame.width, height: height / frame.height },
      descriptor: descriptors.get(detection) };
  });
}

export function snapshotFrame(canvas: HTMLCanvasElement, input: CanvasImageSource, width: number, height: number) {
  if (canvas.width !== width) canvas.width = width;
  if (canvas.height !== height) canvas.height = height;
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Trình duyệt chưa hỗ trợ xử lý ảnh.");
  context.drawImage(input, 0, 0, width, height);
}

export function drawFrame(canvas: HTMLCanvasElement, input: CanvasImageSource, width: number, height: number) {
  const scale = Math.min(1, 960 / Math.max(width, height));
  snapshotFrame(canvas, input, Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
}

export async function readFacePhotos(files: File[]) {
  const canvas = document.createElement("canvas");
  const descriptors = [];
  for (const file of files) {
    if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) {
      throw new Error("Chọn ảnh JPG, PNG hoặc WebP.");
    }
    if (file.size > 20 * 1024 * 1024) {
      throw new Error("Ảnh vượt 20 MB. Chọn ảnh nhẹ hơn hoặc dùng quét bằng camera.");
    }
    const bitmap = await createImageBitmap(file).catch(() => {
      throw new Error("Không mở được ảnh. Hãy thử ảnh khác hoặc dùng quét bằng camera.");
    });
    try {
      drawFrame(canvas, bitmap, bitmap.width, bitmap.height);
      const faces = await detectFaces(canvas, undefined, { inputSize: 416, scoreThreshold: 0.55 });
      if (faces.length !== 1) throw new Error("Mỗi ảnh cần có đúng một khuôn mặt rõ.");
      if (Math.min(faces[0].box.width, faces[0].box.height) < 48)
        throw new Error("Khuôn mặt quá nhỏ trong ảnh. Hãy cắt ảnh sát hơn hoặc dùng quét bằng camera.");
      descriptors.push(faces[0].descriptor);
    } finally {
      bitmap.close();
      canvas.width = 0;
      canvas.height = 0;
    }
  }
  return descriptors;
}
