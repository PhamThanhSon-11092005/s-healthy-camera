export function receiveCamera(
  video: HTMLVideoElement,
  negotiate: (offer: string, signal: AbortSignal) => Promise<{ sdp: string }>,
  onTrack: () => void,
  onFailure: (error?: unknown) => void,
) {
  const peer = new RTCPeerConnection();
  const controller = new AbortController();
  const options = { signal: controller.signal };
  let disconnected: number | undefined;
  let media: MediaStream | undefined;

  function close() {
    controller.abort();
    window.clearTimeout(disconnected);
    peer.close();
    if (media && video.srcObject === media) video.srcObject = null;
  }

  peer.addEventListener("track", ({ track }) => {
    if (track.kind !== "video") return;
    media = new MediaStream([track]);
    video.srcObject = media;
    track.addEventListener("ended", () => onFailure(), options);
    onTrack();
  }, options);
  peer.addEventListener("connectionstatechange", () => {
    window.clearTimeout(disconnected);
    if (peer.connectionState === "failed") onFailure();
    if (peer.connectionState === "disconnected")
      disconnected = window.setTimeout(() => onFailure(), 2000);
  }, options);

  async function start() {
    peer.addTransceiver("video", { direction: "recvonly" });
    await peer.setLocalDescription(await peer.createOffer());
    controller.signal.throwIfAborted();
    if (!peer.localDescription?.sdp) throw new Error("Không tạo được phiên WebRTC.");
    // MediaMTX provides its candidates in the answer. The browser starts ICE
    // checks from its own socket, so signaling does not wait for local candidates.
    const answer = await negotiate(peer.localDescription.sdp, controller.signal);
    controller.signal.throwIfAborted();
    await peer.setRemoteDescription({ type: "answer", sdp: answer.sdp });
  }

  void start().catch(error => { if (!controller.signal.aborted) onFailure(error); });
  return close;
}
