package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.camera.CameraMonitorLease;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class MonitorRuntime {
    private static final long FRESH_MILLIS = 12_000;
    private static final long FRAME_RETENTION = 25_000;
    private static final long MAX_SKEW_MILLIS = 500;
    private final Clock clock;
    private final CameraMonitorLease leases;
    private final LocalMonitorWorkerManager localWorkers;
    private final Map<UUID, State> observations = new ConcurrentHashMap<>();

    public MonitorRuntime(Clock clock, CameraMonitorLease leases, LocalMonitorWorkerManager localWorkers) {
        this.clock = clock;
        this.leases = leases;
        this.localWorkers = localWorkers;
    }

    public enum Phase { CONNECTING, OBSERVED, NO_RELIABLE_POSE, REPEATED_FRAME, FROZEN, SOURCE_UNAVAILABLE }
    public record Point(@Min(0) @Max(32) int index, @DecimalMin("0") @DecimalMax("1") double x,
                        @DecimalMin("0") @DecimalMax("1") double y) {}
    public record Pose(@NotNull @Size(min=1, max=33) List<@NotNull @Valid Point> points, UUID profileId) {}
    public record Frame(@Positive long mediaTimeMs, @NotNull @Size(min=1, max=8) List<@NotNull @Valid Pose> poses) {}
    public record DisplayPose(List<Point> points, String profileName) {}
    public record DisplayFrame(long mediaTimeMs, List<DisplayPose> poses) {}
    public record Report(@NotNull Phase phase, @Valid Frame frame, boolean synchronizedMedia) {}
    public record Summary(String workerStatus, Instant lastUpdatedAt) {}
    private record State(UUID lease, Phase phase, long refreshedAt, List<Frame> frames) {}

    public void observe(UUID camera, UUID lease, Report report) {
        leases.requireActive(camera, lease, true);
        long now = clock.instant().toEpochMilli();
        Frame incoming = report.frame();
        boolean validFrame = incoming != null && incoming.mediaTimeMs() >= now - FRAME_RETENTION
                && incoming.mediaTimeMs() <= now + 2000;
        observations.entrySet().removeIf(entry -> entry.getValue().refreshedAt() < now - FRAME_RETENTION * 2);
        observations.compute(camera, (key, old) -> {
            List<Frame> next = new ArrayList<>();
            if (report.phase() == Phase.OBSERVED && report.synchronizedMedia() && old != null && old.lease().equals(lease)
                    && old.refreshedAt() >= now - FRESH_MILLIS) {
                old.frames().stream().filter(frame -> frame.mediaTimeMs() >= now - FRAME_RETENTION).forEach(next::add);
            }
            if (report.synchronizedMedia() && validFrame && report.phase() == Phase.OBSERVED) {
                next.add(incoming);
            }
            return new State(lease, report.phase(), now, List.copyOf(next.subList(Math.max(0, next.size() - 160), next.size())));
        });
    }

    public Summary summary(UUID camera) {
        State current = observations.get(camera);
        if (current == null) return new Summary(localWorkers.setupFailed() ? "SETUP_FAILED" : "WAITING", null);
        boolean active = leases.liveLease(camera).filter(current.lease()::equals).isPresent();
        boolean fresh = current.refreshedAt() >= clock.instant().toEpochMilli() - FRESH_MILLIS;
        String phase = fresh && (active || current.phase() == Phase.SOURCE_UNAVAILABLE)
                ? current.phase().name() : "STALE";
        return new Summary(phase, Instant.ofEpochMilli(current.refreshedAt()));
    }

    public Optional<Frame> find(UUID camera, long mediaTimeMs) {
        long now = clock.instant().toEpochMilli();
        if (mediaTimeMs < now - FRAME_RETENTION || mediaTimeMs > now + 2000) return Optional.empty();
        State current = observations.get(camera);
        if (current == null || current.refreshedAt() < now - FRESH_MILLIS
                || leases.liveLease(camera).filter(current.lease()::equals).isEmpty()) return Optional.empty();
        return current.frames().stream()
                .filter(frame -> Math.abs(frame.mediaTimeMs() - mediaTimeMs) <= MAX_SKEW_MILLIS)
                .min(Comparator.comparingLong(frame -> Math.abs(frame.mediaTimeMs() - mediaTimeMs)));
    }
}

