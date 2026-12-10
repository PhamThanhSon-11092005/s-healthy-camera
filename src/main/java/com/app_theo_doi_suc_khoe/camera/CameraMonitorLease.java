package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.monitor.LocalMonitorWorkerManager;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CameraMonitorLease {
    private static final long LEASE_SECONDS = 30;
    private final CameraRepository cameras;
    private final LocalMonitorWorkerManager localWorkers;
    private final MediaMtxClient media;
    private final JdbcTemplate db;
    private final Clock clock;
    @Value("${app.monitor.key:}") private String key;
    @Value("${app.monitor.camera-id:}") private String allowedCamera;
    @Value("${app.monitor.allow-replay:false}") private boolean allowReplay;

    public record Lease(UUID id, String playlist, String rtspUrl) {
        @Override public String toString() { return "MonitorLease[redacted]"; }
    }

    public void authorize(String credential, UUID cameraId) {
        if (key.length() < 32 || !sameSecret(key, credential)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid monitor credential.");
        }
        boolean configuredCamera = cameraId.toString().equalsIgnoreCase(allowedCamera);
        if (!configuredCamera && !localWorkers.isManaged(cameraId)) throw ApiException.notFound();
    }

    private static boolean sameSecret(String expected, String provided) {
        return provided != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }

    public void validateMonitoringRequest(UUID accountId, UUID cameraId, boolean enabled) {
        Camera camera = cameras.findByIdAndOwnerId(cameraId, accountId).orElseThrow(ApiException::notFound);
        if (!enabled) throw new ApiException(HttpStatus.CONFLICT, "Giám sát nền tự động theo trạng thái camera.");
        if (!camera.isEnabled()) throw ApiException.badRequest("Camera đang tắt.");
    }

    @Transactional
    public Lease renew(UUID cameraId, UUID current, boolean replay) {
        Camera camera = cameras.lockById(cameraId).orElseThrow(ApiException::notFound);
        if (!camera.isEnabled() || (replay && !allowReplay)) {
            throw new ApiException(HttpStatus.CONFLICT, "Monitoring unavailable for this camera.");
        }
        UUID active = db.query("SELECT monitor_lease FROM cameras WHERE id=? AND monitor_until>?",
                (rs, row) -> rs.getObject(1, UUID.class), cameraId, now()).stream().findFirst().orElse(null);
        boolean activeReplay = Boolean.TRUE.equals(db.queryForObject("SELECT monitor_replay FROM cameras WHERE id=?",
                Boolean.class, cameraId));
        if ((active == null && current != null) || (active != null && (!active.equals(current) || replay != activeReplay))) {
            throw new ApiException(HttpStatus.CONFLICT, "Monitoring lease expired or in use.");
        }
        UUID leaseId = active == null ? UUID.randomUUID() : active;
        if (!replay && active == null) media.configure(camera);
        db.update("UPDATE cameras SET monitor_lease=?, monitor_until=?, monitor_replay=? WHERE id=?",
                leaseId, Timestamp.from(clock.instant().plusSeconds(LEASE_SECONDS)), replay, cameraId);
        String playlist = replay ? null : "/api/internal/monitor/" + cameraId + "/leases/" + leaseId + "/hls/index.m3u8";
        return new Lease(leaseId, playlist, replay ? null : media.monitorRtspUrl(cameraId));
    }

    @Transactional
    public void release(UUID cameraId, UUID leaseId) {
        cameras.lockById(cameraId).orElseThrow(ApiException::notFound);
        db.update("UPDATE cameras SET monitor_lease=NULL, monitor_until=NULL WHERE id=? AND monitor_lease=?",
                cameraId, leaseId);
    }

    public void requireActive(UUID cameraId, UUID leaseId, boolean mediaOnly) {
        Integer count = db.queryForObject("""
                SELECT COUNT(*) FROM cameras
                WHERE id=? AND enabled=TRUE AND monitor_lease=? AND monitor_until>?
                AND (monitor_replay=FALSE OR ?=FALSE)
                """, Integer.class, cameraId, leaseId, now(), mediaOnly);
        if (count == null || count != 1) throw new ApiException(HttpStatus.GONE, "Monitoring lease ended.");
    }

    public Optional<UUID> liveLease(UUID cameraId) {
        return db.query("""
                SELECT monitor_lease FROM cameras WHERE id=? AND enabled=TRUE
                AND monitor_until>? AND monitor_replay=FALSE
                """, (row, index) -> row.getObject(1, UUID.class), cameraId, now()).stream().findFirst();
    }

    public MediaMtxClient.Media read(UUID cameraId, UUID leaseId, String file) {
        requireActive(cameraId, leaseId, true);
        return media.read(cameraId, file);
    }

    private Timestamp now() {
        return Timestamp.from(clock.instant());
    }
}

