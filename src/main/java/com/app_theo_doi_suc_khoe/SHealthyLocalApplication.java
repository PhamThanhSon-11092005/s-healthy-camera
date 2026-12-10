package com.app_theo_doi_suc_khoe;

import com.app_theo_doi_suc_khoe.camera.MonitorRtsp;
import java.awt.Desktop;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

public class SHealthyLocalApplication {
    private static final System.Logger LOG = System.getLogger(SHealthyLocalApplication.class.getName());
    private static final String LOOPBACK = "127.0.0.1";

    public static void main(String[] args) throws IOException, InterruptedException {
        Path root = Path.of("").toAbsolutePath();
        Path dotenv = root.resolve(".env");
        if (!Files.isRegularFile(dotenv) || !Files.isRegularFile(root.resolve("frontend/package.json"))) {
            throw new IOException("Run S-Healthy Local from the project folder containing .env and frontend/.");
        }

        boolean openBrowser = Boolean.parseBoolean(System.getProperty("shealthy.local.open-browser", "true"));
        URI frontendUrl = URI.create("http://" + LOOPBACK + ":" + Integer.getInteger("shealthy.local.frontend-port", 5174));
        requireFreePort(frontendUrl.getPort());
        List<Process> children = new CopyOnWriteArrayList<>();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> stopChildren(children),
                "shealthy-local-shutdown"));

        System.setProperty("spring.devtools.restart.enabled", "false");
        SpringApplication application = new SpringApplication(AppTheoDoiSucKhoeApplication.class);
        Map<String, Object> defaults = readDotenv(dotenv);
        defaults.put("MONITOR_KEY", ensureMonitorKey(dotenv, defaults));
        defaults.put("app.monitor.local-worker.enabled", "true");
        defaults.put("app.monitor.local-worker.face-page", frontendUrl + "/monitor-face.html");
        defaults.put("server.address", LOOPBACK);
        application.setDefaultProperties(defaults);
        application.setHeadless(!openBrowser);
        ConfigurableApplicationContext context = application.run(args);
        try {
            startMediaMtx(root, context.getEnvironment(), children);
            int backendPort = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            Process frontend = startFrontend(root.resolve("frontend"), frontendUrl, backendPort, children);
            waitForFrontend(frontendUrl, frontend);
            LOG.log(System.Logger.Level.INFO, "S-Healthy is ready at {0}", frontendUrl);
            if (openBrowser) {
                openBrowser(frontendUrl);
            }
        } catch (IOException | InterruptedException | RuntimeException failure) {
            stopChildren(children);
            context.close();
            throw failure;
        }
    }

    private static Map<String, Object> readDotenv(Path path) throws IOException {
        Map<String, Object> properties = new HashMap<>();
        for (String line : Files.readAllLines(path)) {
            String entry = line.trim();
            if (entry.isEmpty() || entry.startsWith("#")) {
                continue;
            }
            int equals = entry.indexOf('=');
            if (equals < 1 || !entry.substring(0, equals).trim().matches("[A-Z_][A-Z_0-9]*")) {
                throw new IOException("Invalid .env entry. Use NAME=value.");
            }
            String value = entry.substring(equals + 1).trim();
            if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                    || (value.startsWith("'") && value.endsWith("'")))) {
                value = value.substring(1, value.length() - 1);
            }
            properties.put(entry.substring(0, equals).trim(), value);
        }
        return properties;
    }

    private static String ensureMonitorKey(Path dotenv, Map<String, Object> properties) throws IOException {
        String key = System.getenv("MONITOR_KEY");
        if (key == null || key.isBlank()) {
            Object value = properties.get("MONITOR_KEY");
            key = value == null ? null : value.toString();
        }
        if (key == null || key.isBlank()) {
            byte[] random = new byte[48];
            new SecureRandom().nextBytes(random);
            key = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            String current = Files.readString(dotenv, StandardCharsets.UTF_8);
            String separator = current.isEmpty() || current.endsWith("\n") || current.endsWith("\r") ? "" : System.lineSeparator();
            Files.writeString(dotenv, separator + "MONITOR_KEY=" + key + System.lineSeparator(), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.APPEND);
            LOG.log(System.Logger.Level.INFO, "Created a private local monitor key in .env.");
        }
        if (!key.matches("[A-Za-z0-9_-]{32,256}")) {
            throw new IOException("MONITOR_KEY in .env must be 32-256 URL-safe characters.");
        }
        return key;
    }

    private static Process startFrontend(Path folder, URI url, int backendPort, List<Process> children)
            throws IOException, InterruptedException {
        Path vite = folder.resolve("node_modules/vite/bin/vite.js");
        if (!Files.isRegularFile(vite)) {
            LOG.log(System.Logger.Level.INFO, "Installing frontend dependencies with npm ci.");
            Process install = child(folder, "cmd.exe", "/d", "/c", "npm.cmd", "ci").start();
            children.add(install);
            if (install.waitFor() != 0) {
                throw new IOException("npm ci failed. Check the npm output above.");
            }
            children.remove(install);
        }
        ProcessBuilder builder = child(folder, "node", vite.toString(), "--port", Integer.toString(url.getPort()));
        builder.environment().put("SHEALTHY_BACKEND_URL", "http://" + LOOPBACK + ":" + backendPort);
        Process frontend = builder.start();
        children.add(frontend);
        return frontend;
    }

    private static void startMediaMtx(Path root, Environment environment, List<Process> children) {
        URI api = URI.create(environment.getRequiredProperty("app.streaming.api-url"));
        URI hls = URI.create(environment.getRequiredProperty("app.streaming.hls-url"));
        URI webrtc = URI.create(environment.getRequiredProperty("app.streaming.webrtc-url"));
        if (!isLocalHttp(api) || !isLocalHttp(hls) || !isLocalHttp(webrtc)) {
            return;
        }
        boolean apiInUse = isListening(api.getPort());
        boolean hlsInUse = isListening(hls.getPort());
        if (apiInUse && hlsInUse) {
            LOG.log(System.Logger.Level.INFO, "Using the existing MediaMTX listeners.");
            return;
        }
        String password = environment.getProperty("app.streaming.internal-password", "");
        Path executable = root.resolve("target/camera-tools/mediamtx/mediamtx.exe");
        if (apiInUse || hlsInUse || password.isBlank() || !Files.isRegularFile(executable)) {
            LOG.log(System.Logger.Level.WARNING, "MediaMTX could not start. Check its ports, executable and streaming password.");
            return;
        }

        ProcessBuilder builder = child(root, executable.toString(), root.resolve("deploy/mediamtx.yml").toString());
        Map<String, String> variables = builder.environment();
        variables.keySet().removeIf(name -> name.startsWith("MTX_"));
        variables.put("MTX_APIADDRESS", LOOPBACK + ":" + api.getPort());
        variables.put("MTX_HLSADDRESS", LOOPBACK + ":" + hls.getPort());
        variables.put("MTX_WEBRTCADDRESS", LOOPBACK + ":" + webrtc.getPort());
        variables.put("MTX_WEBRTCLOCALUDPADDRESS", LOOPBACK + ":8189");
        variables.put("MTX_AUTHINTERNALUSERS_0_USER", environment.getProperty("app.streaming.internal-user", "shealthy"));
        variables.put("MTX_AUTHINTERNALUSERS_0_PASS", password);
        variables.put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_0_ACTION", "api");
        variables.put("MTX_AUTHINTERNALUSERS_0_PERMISSIONS_1_ACTION", "read");
        if ("rtsp".equalsIgnoreCase(environment.getProperty("app.streaming.monitor-transport"))) {
            int rtspPort = environment.getRequiredProperty("app.streaming.rtsp-port", Integer.class);
            if (rtspPort > 0 && rtspPort <= 65535 && rtspPort != api.getPort() && rtspPort != hls.getPort()
                    && rtspPort != webrtc.getPort() && !isListening(rtspPort)) {
                variables.put("MTX_RTSP", "yes");
                variables.put("MTX_RTSPADDRESS", LOOPBACK + ":" + rtspPort);
                variables.put("MTX_RTSPTRANSPORTS", "tcp");
                variables.put("MTX_AUTHINTERNALUSERS_1_USER", MonitorRtsp.USER);
                variables.put("MTX_AUTHINTERNALUSERS_1_PASS", MonitorRtsp.readerPassword(password));
                variables.put("MTX_AUTHINTERNALUSERS_1_IPS", LOOPBACK);
                variables.put("MTX_AUTHINTERNALUSERS_1_PERMISSIONS_0_ACTION", "read");
                variables.put("MTX_AUTHINTERNALUSERS_1_PERMISSIONS_0_PATH", MonitorRtsp.PATHS);
            } else {
                LOG.log(System.Logger.Level.WARNING, "The internal RTSP port is unavailable. The monitor can use HLS.");
            }
        }
        try {
            Process mediaMtx = builder.start();
            children.add(mediaMtx);
            mediaMtx.onExit().thenAccept(process -> {
                if (children.remove(process) && process.exitValue() != 0) {
                    LOG.log(System.Logger.Level.WARNING, "MediaMTX exited with code {0}.", process.exitValue());
                }
            });
        } catch (IOException failure) {
            LOG.log(System.Logger.Level.WARNING, "Could not launch MediaMTX.", failure);
        }
    }

    private static boolean isLocalHttp(URI uri) {
        return "http".equalsIgnoreCase(uri.getScheme()) && uri.getPort() > 0
                && (LOOPBACK.equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost()));
    }

    private static void requireFreePort(int port) throws IOException {
        if (isListening(port)) {
            throw new IOException("Frontend port " + port + " is already in use. Stop the previous Vite server first.");
        }
    }

    private static boolean isListening(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(LOOPBACK, port), 250);
            return true;
        } catch (IOException failure) {
            return false;
        }
    }

    private static ProcessBuilder child(Path directory, String... command) {
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).inheritIO();
        builder.environment().remove("DB_PASSWORD");
        builder.environment().remove("CAMERA_ENCRYPTION_KEY");
        builder.environment().remove("STREAMING_INTERNAL_PASSWORD");
        builder.environment().remove("MONITOR_KEY");
        builder.environment().remove("MONITOR_CAMERA_ID");
        builder.environment().remove("MONITOR_MOCK_CALLBACK_KEY");
        return builder;
    }

    private static void waitForFrontend(URI url, Process frontend) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(1)).build();
        try (HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofMillis(500)).build()) {
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (frontend.isAlive() && System.nanoTime() < deadline) {
                try {
                    if (client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200) {
                        return;
                    }
                } catch (IOException notReady) {
                    // Vite has not started listening yet.
                }
                Thread.sleep(250);
            }
        }
        throw new IOException("Vite did not start at " + url + ". Check the Vite output above.");
    }

    private static void openBrowser(URI url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(url);
            }
        } catch (IOException | UnsupportedOperationException | SecurityException failure) {
            LOG.log(System.Logger.Level.WARNING, "Open S-Healthy manually at {0}", url);
        }
    }

    private static void stopChildren(List<Process> children) {
        for (Process process : children) {
            if (children.remove(process)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        }
    }
}
