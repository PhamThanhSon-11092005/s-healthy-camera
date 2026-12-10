"""Authenticated communication with the Spring Boot monitor endpoints."""
import base64
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import re
from secrets import token_urlsafe
from threading import Event, Lock, Thread
import time
from types import SimpleNamespace
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


class NoRedirects(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class MonitorApi:
    def __init__(self, base, camera, key):
        url = urlsplit(base)
        if (url.scheme not in {"https", "http"} or not url.hostname or url.username or url.path not in {"", "/"}
                or url.query or url.fragment or (url.scheme == "http" and url.hostname not in {"127.0.0.1", "::1", "localhost"})):
            raise ValueError("Use an HTTPS backend origin or HTTP over loopback.")
        if not key or not re.fullmatch(r"[A-Za-z0-9_-]{32,256}", key):
            raise ValueError("Set MONITOR_KEY to an alphanumeric URL-safe secret of at least 32 characters.")
        self.base = base.rstrip("/")
        self.path = f"/api/internal/monitor/{camera}"
        self.key = key
        self.camera = camera
        self.opener = build_opener(NoRedirects())
        self.lease = None
        self.rtsp_url = None

    def request(self, path, method, body=None, timeout=17):
        payload = None if body is None else json.dumps(body, allow_nan=False).encode()
        req = Request(self.base + path, data=payload, method=method,
                      headers={"X-Monitor-Key": self.key, "Content-Type": "application/json"})
        with self.opener.open(req, timeout=timeout) as response:
            data = response.read()
            return json.loads(data) if data else None

    def renew(self, replay=False):
        params = {"replay": str(replay).lower()}
        if self.lease:
            params["current"] = self.lease
        response = self.request(self.path + "/lease?" + urlencode(params), "POST")
        self.lease = response["id"]
        self.rtsp_url = None
        rtsp_url = response.get("rtspUrl")
        if rtsp_url is not None and not replay:
            path = re.escape(f"/camera-{self.camera}")
            valid = isinstance(rtsp_url, str) and re.fullmatch(
                rf"rtsp://shealthy-monitor:[0-9a-f]{{64}}@127\.0\.0\.1:([0-9]{{1,5}}){path}", rtsp_url)
            if not valid or not 1 <= int(valid.group(1)) <= 65535:
                raise ValueError("Unexpected internal RTSP source.")
            self.rtsp_url = rtsp_url
        playlist = response.get("playlist")
        if playlist:
            expected = f"{self.path}/leases/{self.lease}/hls/index.m3u8"
            if playlist != expected:
                raise ValueError("Unexpected internal playlist path")
            return playlist
        return None

    def release(self):
        if self.lease:
            try:
                self.request(f"{self.path}/leases/{self.lease}", "DELETE")
            except OSError:
                pass
            self.lease = None
        self.rtsp_url = None

    @staticmethod
    def event_payload(event, epoch):
        occurred = min(datetime.now(timezone.utc).timestamp(), epoch + event.ts)
        return {
            "eventId": event.event_id, "trackId": event.track_id, "kind": event.kind,
            "occurredAt": datetime.fromtimestamp(occurred, timezone.utc).isoformat(),
            "profileId": event.profile_id, "previousEventId": event.previous_event_id, "evidence": event.evidence,
        }

    def publish_payload(self, payload):
        return self.request(f"{self.path}/leases/{self.lease}/events", "POST", payload)

    def publish(self, event, epoch):
        return self.publish_payload(self.event_payload(event, epoch))

    def recognize(self, descriptors):
        return self.request(f"{self.path}/leases/{self.lease}/recognize", "POST", {"descriptors": descriptors})

    def observe(self, phase, frame=None, synchronized=False):
        try:
            self.request(f"{self.path}/leases/{self.lease}/observation", "POST",
                         {"phase": phase, "frame": frame, "synchronizedMedia": synchronized}, timeout=2)
        except OSError:
            pass  # Overlay and status must never prevent incident detection.

    def read_media(self, path):
        req = Request(self.base + path, headers={"X-Monitor-Key": self.key})
        with self.opener.open(req, timeout=17) as response:
            maximum = 16 * 1024 * 1024
            content = response.read(maximum + 1)
            if len(content) > maximum:
                raise OSError("Stream segment too large")
            return content, response.headers.get_content_type()


class LocalMedia:
    """Give OpenCV a loopback URL without relying on its FFmpeg header options on Windows."""
    def __init__(self, api, playlist):
        self.clock = HlsMediaClock()
        private_path = "/" + token_urlsafe(24) + "/"
        upstream = playlist.rsplit("/", 1)[0] + "/"

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass

            def do_GET(self):
                if not self.path.startswith(private_path):
                    self.send_error(404)
                    return
                filename = self.path[len(private_path):]
                if not re.fullmatch(r"[A-Za-z0-9_-]+\.(m3u8|mp4|m4s|ts)", filename):
                    self.send_error(404)
                    return
                try:
                    content, content_type = api.read_media(upstream + filename)
                    if filename.endswith(".m3u8"):
                        self_clock.playlist(content.decode("utf-8", errors="replace"))
                    else:
                        self_clock.segment(filename)
                except HTTPError as error:
                    self.send_error(error.code)
                    return
                except OSError:
                    self.send_error(502)
                    return
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", content_type)
                    self.send_header("Content-Length", str(len(content)))
                    self.end_headers()
                    self.wfile.write(content)
                except OSError:
                    pass

        self_clock = self.clock
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.thread = Thread(target=self.server.serve_forever, daemon=True)
        self.url = f"http://127.0.0.1:{self.server.server_port}{private_path}index.m3u8"

    def __enter__(self):
        self.thread.start()
        return self.url

    def __exit__(self, *_):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join()


class HlsMediaClock:
    """Correlate the first decoded frame with a dated HLS segment."""
    def __init__(self):
        self.lock = Lock()
        self.starts = {}
        self.first_segment = None
        self.disabled = False

    def playlist(self, body):
        start = duration = None
        segments = {}
        for line in body.splitlines():
            if line == "#EXT-X-DISCONTINUITY":
                self.invalidate()
                return
            if line.startswith("#EXT-X-PROGRAM-DATE-TIME:"):
                try:
                    stamp = datetime.fromisoformat(line.split(":", 1)[1])
                    start = stamp.timestamp() if stamp.tzinfo else None
                except ValueError:
                    return
            elif line.startswith("#EXTINF:"):
                try:
                    duration = float(line.split(":", 1)[1].split(",", 1)[0])
                except ValueError:
                    return
            elif line and not line.startswith("#") and duration is not None:
                segments[line] = start
                start = None if start is None else start + duration
                duration = None
        if segments:
            with self.lock:
                for name, timestamp in segments.items():
                    previous = self.starts.get(name)
                    if previous is not None and timestamp is not None and abs(previous - timestamp) > 0.12:
                        self.disabled = True
                self.starts.update(segments)
                while len(self.starts) > 64:
                    self.starts.pop(next(iter(self.starts)))

    def segment(self, name):
        with self.lock:
            if self.first_segment is None and name in self.starts:
                self.first_segment = self.starts[name]
                if self.first_segment is None:
                    self.disabled = True

    def epoch(self):
        with self.lock:
            return None if self.disabled else self.first_segment

    def invalidate(self):
        with self.lock:
            self.disabled = True


def match_face_boxes(faces, poses, aspect):
    """Only accept bounding boxes with a one-to-one association to a confident head landmark."""
    hits = []
    for face in faces:
        x, y, w, h = face["box"]
        hits.append([i for i, pose in enumerate(poses) if pose.head is not None
                     and x - w * 0.1 <= pose.head[0] / aspect <= x + w * 1.1
                     and y - h * 0.1 <= pose.head[1] <= y + h * 1.1])
    ambiguous = {i for candidates in hits if len(candidates) > 1 for i in candidates}
    for i in range(len(poses)):
        if sum(i in candidates for candidates in hits) > 1:
            ambiguous.add(i)
    matches = [(i, face["descriptor"]) for face, candidates in zip(faces, hits)
               if len(candidates) == 1 and (i := candidates[0]) not in ambiguous]
    return matches, ambiguous


class FaceBridge:
    def __init__(self, page_url, executable, api):
        from playwright.sync_api import Error, sync_playwright
        parsed = urlsplit(page_url)
        if (parsed.scheme != "http" or parsed.hostname not in {"127.0.0.1", "localhost", "::1"}
                or parsed.username or parsed.path != "/monitor-face.html" or parsed.query or parsed.fragment):
            raise ValueError("Use the local S-Healthy frontend monitor-face.html.")
        self.page_url = page_url
        self.executable = executable or None
        self.api = api
        self._sync_playwright = sync_playwright
        self.browser_error = Error
        self._lock = Lock()
        self._wake = Event()
        self._stop = Event()
        self._ready = False
        self._busy = False
        self._pending = None
        self._completed = None
        self._last_submit = float("-inf")
        self._thread = Thread(target=self._run, name="shealthy-face-bridge", daemon=True)
        self._thread.start()

    def _run(self):
        warned = False
        while not self._stop.is_set():
            runner = browser = None
            try:
                runner = self._sync_playwright().start()
                launch = {"headless": True, "args": ["--use-angle=swiftshader", "--enable-unsafe-swiftshader"]}
                if self.executable:
                    launch["executable_path"] = self.executable
                browser = runner.chromium.launch(**launch)
                page = browser.new_page()
                page.goto(self.page_url, timeout=10_000)
                page.wait_for_function("typeof window.monitorFace === 'function'", timeout=10_000)
                with self._lock:
                    self._ready = True
                if warned:
                    print("Face detector connected.", flush=True)
                    warned = False
                while not self._stop.is_set():
                    self._wake.wait(timeout=0.5)
                    if self._stop.is_set():
                        break
                    with self._lock:
                        task = self._pending
                        self._pending = None
                        self._wake.clear()
                        if task is not None:
                            self._busy = True
                    if task is None:
                        continue
                    try:
                        encoded, track_heads, aspect = task
                        faces = page.evaluate("(png) => window.monitorFace(png)", encoded)
                        pose_heads = [SimpleNamespace(head=head) for _, head in track_heads]
                        matches, ambiguous = match_face_boxes(faces, pose_heads, aspect)
                        updates = []
                        misses = []
                        if matches:
                            identities = self.api.recognize([value for _, value in matches])
                            for (i, _), profile in zip(matches, identities, strict=True):
                                track_id = track_heads[i][0]
                                if profile is not None:
                                    updates.append((track_id, profile))
                                else:
                                    misses.append(track_id)
                        ambiguous_ids = {track_heads[i][0] for i in ambiguous}
                        with self._lock:
                            self._completed = (False, updates, misses, ambiguous_ids)
                    except (OSError, self.browser_error) as error:
                        with self._lock:
                            self._completed = (True, [], [], set())
                        print("Face matching temporarily unavailable. Person identity cleared.", flush=True)
                        if isinstance(error, self.browser_error):
                            break
                    finally:
                        with self._lock:
                            self._busy = False
            except (OSError, self.browser_error):
                if not warned:
                    print("Face detector waiting for local frontend. Retrying in background.", flush=True)
                    warned = True
                self._stop.wait(8.0)
            finally:
                with self._lock:
                    self._ready = False
                    self._busy = False
                    self._pending = None
                if browser is not None:
                    try:
                        browser.close()
                    except Exception:
                        pass
                if runner is not None:
                    try:
                        runner.stop()
                    except Exception:
                        pass

    def close(self):
        self._stop.set()
        self._wake.set()
        self._thread.join(timeout=5)

    def identify(self, frame, poses, tracks):
        import cv2
        with self._lock:
            completed = self._completed
            self._completed = None
            ready = self._ready
            can_submit = ready and not self._busy and self._pending is None

        if completed is not None:
            clear_all, updates, misses, ambiguous_ids = completed
            if clear_all:
                for track in tracks:
                    track.face(None)
            else:
                by_id = {track.id: track for track in tracks}
                for track_id in ambiguous_ids:
                    if (track := by_id.get(track_id)) is not None:
                        track.face(None)
                for track_id in misses:
                    if (track := by_id.get(track_id)) is not None:
                        track.miss_face()
                for track_id, profile in updates:
                    if (track := by_id.get(track_id)) is not None:
                        track.face(profile)

        now = time.monotonic()
        if not can_submit or now - self._last_submit < 0.6 or self._stop.is_set():
            return
        self._last_submit = now
        ok, data = cv2.imencode(".png", frame, [cv2.IMWRITE_PNG_COMPRESSION, 1])
        if not ok:
            return
        encoded = base64.b64encode(data.tobytes()).decode("ascii")
        track_heads = [(track.id, pose.head) for track, pose in zip(tracks, poses)]
        aspect = frame.shape[1] / frame.shape[0]
        with self._lock:
            if self._ready and not self._busy and self._pending is None:
                self._pending = (encoded, track_heads, aspect)
                self._wake.set()

