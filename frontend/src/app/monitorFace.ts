import { detectLiveFaces, loadFaceModel, snapshotFrame } from "../features/recognition/faceModel";

const frame = document.createElement("canvas");
const preview = document.createElement("canvas");
let nextSmallSearch = 0;

async function monitorFace(png: string) {
  const image = new Image();
  image.src = "data:image/png;base64," + png;
  await image.decode();
  snapshotFrame(frame, image, image.naturalWidth, image.naturalHeight);
  const now = performance.now();
  const searchSmallFaces = now >= nextSmallSearch;
  if (searchSmallFaces) nextSmallSearch = now + 1500;
  const faces = await detectLiveFaces(frame, preview, undefined, searchSmallFaces);
  return faces.flatMap(({ box, descriptor }) => descriptor
    ? [{ box: [box.x, box.y, box.width, box.height], descriptor }] : []);
}

Object.assign(window, { monitorFace });
void loadFaceModel().catch(() => {});

