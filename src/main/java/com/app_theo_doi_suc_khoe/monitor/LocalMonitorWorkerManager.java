package com.app_theo_doi_suc_khoe.monitor;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Starts local pose workers for the most recently updated enabled cameras. */
@Service
@RequiredArgsConstructor
public class LocalMonitorWorkerManager {
    private static final System.Logger LOG = System.getLogger(LocalMonitorWorkerManager.class.getName());
    private static final String MODEL_URL = "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task";
    private static final String MODEL_SHA256 = "59929e1d1ee95287735ddd833b19cf4ac46d29bc7afddbbf6753c459690d574a";

    private final JdbcTemplate db;
    @Value("${app.monitor.local-worker.enabled:false}") private boolean enabled;
    @Value("${app.monitor.key:}") private String monitorKey;
    @Value("${server.port:8080}") private int serverPort;
    @Value("${app.monitor.local-worker.max-workers:4}") private int maxWorkers;
    @Value("${app.monitor.local-worker.face-page:http://127.0.0.1:5174/monitor-face.html}") private String facePage;
    @Value("${app.monitor.local-worker.chromium:}") private String configuredChromium;

    private final Map<UUID, Process> workers = new ConcurrentHashMap<>();
    private final Map<UUID, Long> retryAfter = new ConcurrentHashMap<>();
    private volatile boolean setupInProgress;
    private volatile boolean setupReady;
    private volatile String setupError;
    private volatile long setupRetryAfter;
    private volatile Path python;
    private volatile Path model;
    private volatile boolean faceReady;
    private volatile String chromiumExecutable;
    private final Path root = Path.of("").toAbsolutePath();
    private final Path workerHome = root.resolve(".shealthy-worker");

    @PostConstruct
    void initialize() {
        if (!enabled) return;
        beginSetup();
    }

    private synchronized void beginSetup() {
        if (!enabled || setupReady || setupInProgress) return;
        setupInProgress = true;
        setupRetryAfter = System.currentTimeMillis() + 60_000;
        Thread.ofPlatform().daemon().name("shealthy-monitor-setup").start(() -> {
            try {
                prepareRuntime();
                setupReady = true;
                setupError = null;
                LOG.log(System.Logger.Level.INFO, "Local pose worker runtime is ready.");
            } catch (Exception failure) {
                setupError = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                LOG.log(System.Logger.Level.ERROR, "Local pose worker setup failed: {0}", setupError);
            } finally {
                setupInProgress = false;
            }
        });
    }

    public boolean isEnabled() { return enabled; }
    public boolean setupFailed() { return enabled && !setupReady && setupError != null; }

    public boolean isManaged(UUID cameraId) {
        Process process = workers.get(cameraId);
        return enabled && process != null && process.isAlive();
    }

    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    void reconcile() {
        if (!enabled) return;
        if (!setupReady) {
            if (!setupInProgress && setupRetryAfter > 0 && System.currentTimeMillis() >= setupRetryAfter) beginSetup();
            return;
        }
        try {
            List<UUID> desired = db.query("""
                    SELECT id FROM cameras WHERE enabled=TRUE
                    ORDER BY updated_at DESC, created_at DESC
                    LIMIT ?
                    """, (row, index) -> row.getObject(1, UUID.class), Math.max(1, Math.min(maxWorkers, 8)));
            Set<UUID> wanted = new HashSet<>(desired);
            for (UUID id : desired) startWorker(id);
            for (UUID id : List.copyOf(workers.keySet())) {
                if (!wanted.contains(id)) stopWorker(id);
            }
        } catch (Exception failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not synchronize local pose workers with saved cameras.", failure);
        }
    }

    private synchronized void startWorker(UUID cameraId) {
        Process current = workers.get(cameraId);
        if (current != null && current.isAlive()) return;
        if (current != null) workers.remove(cameraId, current);
        long now = System.currentTimeMillis();
        if (retryAfter.getOrDefault(cameraId, 0L) > now) return;
        List<String> command = new ArrayList<>(List.of(python.toString(), root.resolve("worker/monitor.py").toString(), "live",
                "--model", model.toString(), "--api", "http://127.0.0.1:" + serverPort, "--camera", cameraId.toString()));
        if (faceReady && facePage != null && !facePage.isBlank()) {
            command.add("--face-page");
            command.add(facePage);
            if (chromiumExecutable != null && !chromiumExecutable.isBlank()) {
                command.add("--chromium");
                command.add(chromiumExecutable);
            }
        }
        try {
            ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).inheritIO();
            Map<String, String> env = builder.environment();
            env.remove("DB_PASSWORD");
            env.remove("CAMERA_ENCRYPTION_KEY");
            env.remove("STREAMING_INTERNAL_PASSWORD");
            env.put("MONITOR_KEY", monitorKey);
            Process process = builder.start();
            workers.put(cameraId, process);
            retryAfter.remove(cameraId);
            process.onExit().thenAccept(exited -> {
                workers.remove(cameraId, exited);
                retryAfter.put(cameraId, System.currentTimeMillis() + 5000);
                if (exited.exitValue() != 0) {
                    LOG.log(System.Logger.Level.WARNING, "Pose worker for camera {0} exited with code {1}.", cameraId, exited.exitValue());
                }
            });
            LOG.log(System.Logger.Level.INFO, "Started local pose worker for camera {0}.", cameraId);
        } catch (IOException failure) {
            retryAfter.put(cameraId, now + 15000);
            LOG.log(System.Logger.Level.WARNING, "Could not start local pose worker for camera {0}.", cameraId, failure);
        }
    }

    private synchronized void stopWorker(UUID cameraId) {
        retryAfter.remove(cameraId);
        Process process = workers.remove(cameraId);
        if (process == null) return;
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        try {
            if (!process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private void prepareRuntime() throws Exception {
        if (monitorKey == null || !monitorKey.matches("[A-Za-z0-9_-]{32,256}")) {
            throw new IllegalStateException("MONITOR_KEY must contain 32-256 URL-safe characters.");
        }
        Files.createDirectories(workerHome);
        Path pythonHome = workerHome.resolve("venv");
        Path pythonExe = pythonHome.resolve("Scripts/python.exe");
        if (!Files.isRegularFile(pythonExe)) {
            List<String> systemPython = findPython312();
            if (systemPython == null) systemPython = installPython312();
            List<String> command = new ArrayList<>(systemPython);
            command.addAll(List.of("-m", "venv", pythonHome.toString()));
            run(command, Duration.ofMinutes(5));
        }

        Path modelPath = workerHome.resolve("pose_landmarker_lite.task");
        downloadModel(modelPath);
        Path requirements = root.resolve("worker/requirements.txt");
        String requirementHash = sha256(Files.readAllBytes(requirements));
        Path marker = workerHome.resolve("requirements.sha256");
        boolean installed = Files.isRegularFile(marker) && Files.readString(marker).strip().equals(requirementHash)
                && run(List.of(pythonExe.toString(), "-c", "import mediapipe, cv2, numpy"), Duration.ofSeconds(30), false) == 0;
        if (!installed) {
            run(List.of(pythonExe.toString(), "-m", "pip", "install", "--disable-pip-version-check", "-r", requirements.toString()), Duration.ofMinutes(15));
            Files.writeString(marker, requirementHash, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        }
        prepareFaceRuntime(pythonExe);
        python = pythonExe;
        model = modelPath;
    }

    private void prepareFaceRuntime(Path pythonExe) {
        faceReady = false;
        chromiumExecutable = null;
        if (facePage == null || facePage.isBlank()) return;
        Path faceRequirements = root.resolve("worker/requirements-face.txt");
        if (!Files.isRegularFile(faceRequirements)) return;
        try {
            String faceHash = sha256(Files.readAllBytes(faceRequirements));
            Path faceMarker = workerHome.resolve("requirements-face.sha256");
            boolean installed = Files.isRegularFile(faceMarker) && Files.readString(faceMarker).strip().equals(faceHash)
                    && run(List.of(pythonExe.toString(), "-c", "import playwright.sync_api"), Duration.ofSeconds(30), false) == 0;
            if (!installed) {
                run(List.of(pythonExe.toString(), "-m", "pip", "install", "--disable-pip-version-check", "-r", faceRequirements.toString()), Duration.ofMinutes(10));
                Files.writeString(faceMarker, faceHash, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            chromiumExecutable = findChromium();
            faceReady = true;
        } catch (Exception failure) {
            LOG.log(System.Logger.Level.WARNING, "Local face recognition dependencies could not be prepared; continuing with pose-only monitoring.", failure);
        }
    }

    private String findChromium() {
        if (configuredChromium != null && !configuredChromium.isBlank() && Files.isRegularFile(Path.of(configuredChromium))) {
            return configuredChromium;
        }
        String programFiles = System.getenv("ProgramFiles");
        String programFilesX86 = System.getenv("ProgramFiles(x86)");
        String local = System.getenv("LOCALAPPDATA");
        for (String candidate : List.of(
                programFiles == null ? "" : Path.of(programFiles, "Google", "Chrome", "Application", "chrome.exe").toString(),
                programFilesX86 == null ? "" : Path.of(programFilesX86, "Google", "Chrome", "Application", "chrome.exe").toString(),
                local == null ? "" : Path.of(local, "Google", "Chrome", "Application", "chrome.exe").toString(),
                programFilesX86 == null ? "" : Path.of(programFilesX86, "Microsoft", "Edge", "Application", "msedge.exe").toString(),
                programFiles == null ? "" : Path.of(programFiles, "Microsoft", "Edge", "Application", "msedge.exe").toString())) {
            if (!candidate.isBlank() && Files.isRegularFile(Path.of(candidate))) return candidate;
        }
        return null;
    }

    private List<String> findPython312() {
        String local = System.getenv("LOCALAPPDATA");
        String programFiles = System.getenv("ProgramFiles");
        for (String path : List.of(
                local == null ? "" : Path.of(local, "Programs", "Python", "Python312", "python.exe").toString(),
                programFiles == null ? "" : Path.of(programFiles, "Python312", "python.exe").toString())) {
            if (!path.isBlank() && Files.isRegularFile(Path.of(path))) return List.of(path);
        }
        for (List<String> command : List.of(List.of("py", "-3.12"), List.of("python"))) {
            try {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                int exit = run(commandWith(command, "--version"), Duration.ofSeconds(8), false, output);
                if (exit == 0 && output.toString().contains("Python 3.12")) return command;
            } catch (Exception ignored) {
                // Try the next launcher.
            }
        }
        return null;
    }

    private List<String> installPython312() throws Exception {
        LOG.log(System.Logger.Level.INFO, "Python 3.12 was not found; installing it for this Windows user with winget.");
        run(List.of("winget", "install", "--id", "Python.Python.3.12", "--exact", "--scope", "user", "--silent",
                "--accept-package-agreements", "--accept-source-agreements"), Duration.ofMinutes(10));
        List<String> pythonCommand = findPython312();
        if (pythonCommand == null) {
            throw new IOException("Python 3.12 was not available after setup. Install Python 3.12 x64 and restart the app.");
        }
        return pythonCommand;
    }

    private static List<String> commandWith(List<String> prefix, String... suffix) {
        List<String> command = new ArrayList<>(prefix);
        command.addAll(List.of(suffix));
        return command;
    }

    private void downloadModel(Path destination) throws Exception {
        if (Files.isRegularFile(destination) && MODEL_SHA256.equals(sha256(Files.readAllBytes(destination)))) return;
        LOG.log(System.Logger.Level.INFO, "Downloading the MediaPipe pose model for local use.");
        Path temporary = destination.resolveSibling(destination.getFileName() + ".download");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(MODEL_URL)).timeout(Duration.ofMinutes(3)).GET().build();
        HttpResponse<Path> response = client.send(request, HttpResponse.BodyHandlers.ofFile(temporary,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE));
        if (response.statusCode() != 200 || Files.size(temporary) > 32L * 1024 * 1024
                || !MODEL_SHA256.equals(sha256(Files.readAllBytes(temporary)))) {
            Files.deleteIfExists(temporary);
            throw new IOException("Pose model download failed checksum validation.");
        }
        try {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private void run(List<String> command, Duration timeout) throws Exception {
        int exit = run(command, timeout, true);
        if (exit != 0) throw new IOException("Setup command failed (exit " + exit + "): " + command.get(0));
    }

    private int run(List<String> command, Duration timeout, boolean showOutput) throws Exception {
        return run(command, timeout, showOutput, null);
    }

    private int run(List<String> command, Duration timeout, boolean showOutput, ByteArrayOutputStream capture) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true);
        if (showOutput) builder.inheritIO();
        Process process = builder.start();
        if (capture != null) process.getInputStream().transferTo(capture);
        if (!process.waitFor(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new IOException("Setup command timed out: " + command.get(0));
        }
        return process.exitValue();
    }

    private static String sha256(byte[] bytes) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
        return HexFormat.of().formatHex(hash);
    }

    @PreDestroy
    void shutdown() {
        for (UUID cameraId : List.copyOf(workers.keySet())) stopWorker(cameraId);
    }
}
