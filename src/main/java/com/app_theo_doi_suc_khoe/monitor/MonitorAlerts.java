package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.camera.*;
import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.incident.CareIncident;
import com.app_theo_doi_suc_khoe.incident.IncidentDtos;
import com.app_theo_doi_suc_khoe.incident.IncidentService;
import com.app_theo_doi_suc_khoe.notification.CareNotification;
import com.app_theo_doi_suc_khoe.notification.CareNotificationService;
import com.app_theo_doi_suc_khoe.profile.CareProfile;
import com.app_theo_doi_suc_khoe.profile.CareProfileRepository;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static com.app_theo_doi_suc_khoe.monitor.MonitorDtos.*;

@Service
@RequiredArgsConstructor
class MonitorAlerts {
    private static final long MAX_LIVE_EVENT_AGE_SECONDS = 30;
    private final CameraRepository cameras;
    private final CameraStreamingService streaming;
    private final CameraMonitorLease leases;
    private final ProfileAccessService profiles;
    private final CareProfileRepository profileRepository;
    private final IncidentService incidents;
    private final CareNotificationService notifications;
    private final MonitorVoice voice;
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final Clock clock;

    private record Stored(UUID id, UUID cameraId, UUID trackId, Kind kind, Instant occurredAt, Instant continuedAt,
                          String evidence, String continuation, UUID incidentId, UUID profileId,
                          Instant acknowledgedAt, String incidentStatus, Instant incidentAcknowledgedAt,
                          String voiceState, Instant checkedAt, String checkResult) {}

    @Transactional
    public EventReceipt record(UUID cameraId, UUID leaseId, Detection body) {
        Camera camera = cameras.lockById(cameraId).orElseThrow(ApiException::notFound);
        leases.requireActive(cameraId, leaseId, false);
        // The camera lock also serializes duplicate deliveries and continuation for this scope.
        var existing = db.queryForList("""
                SELECT a.id FROM camera_ai_alert_events e JOIN camera_ai_alerts a ON a.id=e.alert_id
                WHERE e.id=? AND a.camera_id=?
                """, UUID.class, body.eventId(), cameraId);
        if (!existing.isEmpty()) return new EventReceipt(existing.getFirst(), true);

        UUID alertId = body.eventId();
        if (body.previousEventId() != null) {
            Stored first = get(body.previousEventId(), true);
            if (!cameraId.equals(first.cameraId()) || !body.trackId().equals(first.trackId())
                    || body.kind() != Kind.IMMOBILITY || first.kind() != Kind.FALL
                    || body.occurredAt().isBefore(first.occurredAt())
                    || (body.profileId() != null && first.profileId() != null && !body.profileId().equals(first.profileId()))) {
                throw ApiException.badRequest("Invalid continuation.");
            }
            if (first.continuedAt() != null) throw new ApiException(HttpStatus.CONFLICT, "Continuation already recorded.");
            alertId = first.id();
            db.update("UPDATE camera_ai_alerts SET continued_at=?, continuation_evidence=? WHERE id=?",
                    Timestamp.from(body.occurredAt()), json.writeValueAsString(body.evidence()), alertId);
            if (first.incidentId() != null) incidents.noteSystemContinuation(first.profileId(), first.incidentId(),
                    "Camera ghi nhận tiếp diễn: nghi ngờ nằm bất động.");
        } else {
            // A deleted enrollment may have been matched moments before. Keep the camera alert in that case.
            UUID profileId = body.profileId() != null && matchesScope(camera, body.profileId())
                    ? enrolled(camera.getOwnerId(), body.profileId()) : null;
            db.update("""
                    INSERT INTO camera_ai_alerts(id, camera_id, track_id, kind, occurred_at, evidence, identified_profile_id, scope_profile_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, alertId, cameraId, body.trackId(), body.kind().name(), Timestamp.from(body.occurredAt()),
                    json.writeValueAsString(body.evidence()), profileId, camera.getProfileId());
            if (profileId != null) attach(camera, get(alertId, true), profileId);
            else notifications.send(null, List.of(camera.getOwnerId()), CareNotification.Kind.CAMERA_AI_ALERT, alertId);
            if (Boolean.TRUE.equals(body.historyOnly())
                    || body.occurredAt().isBefore(clock.instant().minusSeconds(MAX_LIVE_EVENT_AGE_SECONDS))) {
                db.update("UPDATE camera_ai_alerts SET voice_state='HISTORICAL' WHERE id=?", alertId);
            } else {
                voice.start(alertId);
            }
        }
        db.update("INSERT INTO camera_ai_alert_events(id, alert_id) VALUES (?, ?)", body.eventId(), alertId);
        return new EventReceipt(alertId, false);
    }

    private UUID enrolled(UUID owner, UUID profileId) {
        var found = db.queryForList("""
                SELECT p.id FROM family_face_templates t JOIN care_profiles p ON p.id=t.profile_id
                WHERE t.profile_id=? AND p.owner_id=? AND t.enabled=TRUE
                """, UUID.class, profileId, owner);
        if (found.isEmpty()) return null;
        if (profileRepository.lockByIdAndOwnerId(profileId, owner).isEmpty()) return null;
        Integer present = db.queryForObject("SELECT COUNT(*) FROM family_face_templates WHERE profile_id=? AND enabled=TRUE",
                Integer.class, profileId);
        return present != null && present > 0 ? profileId : null;
    }

    @Transactional(readOnly=true)
    public List<Alert> list(UUID accountId, int offset) {
        var rows = db.query("""
                SELECT a.*, i.profile_id, i.status AS incident_status, i.acknowledged_at AS incident_acknowledged_at
                FROM camera_ai_alerts a JOIN cameras c ON c.id=a.camera_id
                LEFT JOIN care_incidents i ON i.id=a.incident_id
                WHERE c.owner_id=? OR EXISTS (
                    SELECT 1 FROM camera_view_grants g WHERE g.camera_id=c.id AND g.user_id=? AND
                    (c.profile_id IS NULL OR EXISTS (
                        SELECT 1 FROM profile_caregivers p WHERE p.profile_id=c.profile_id AND p.user_id=g.user_id)))
                ORDER BY CASE WHEN c.owner_id=? AND a.voice_state='HISTORICAL' AND a.checked_at IS NULL
                    THEN 0 ELSE 1 END, a.occurred_at DESC, a.id DESC LIMIT 30 OFFSET ?
                """, MonitorAlerts::map, accountId, accountId, accountId, offset);
        return rows.stream().flatMap(row -> cameras.findById(row.cameraId())
                .map(camera -> view(accountId, camera, row)).stream()).toList();
    }

    @Transactional
    public Alert acknowledge(UUID accountId, UUID id) {
        Camera camera = lockAccessible(accountId, id);
        Stored row = get(id, true);
        if (row.incidentId() == null) {
            if (!camera.getOwnerId().equals(accountId)) throw ApiException.notFound();
            db.update("""
                    UPDATE camera_ai_alerts SET acknowledged_by=?, acknowledged_at=?
                    WHERE id=? AND acknowledged_at IS NULL
                    """, accountId, Timestamp.from(clock.instant()), id);
        } else {
            incidents.acknowledge(accountId, row.profileId(), row.incidentId());
        }
        return view(accountId, camera, get(id, false));
    }

    @Transactional
    public Alert link(UUID accountId, UUID id, UUID profileId) {
        Camera camera = lockAccessible(accountId, id);
        if (!camera.getOwnerId().equals(accountId) || !matchesScope(camera, profileId)) throw ApiException.notFound();
        Stored row = get(id, true);
        if (row.incidentId() == null) {
            profiles.lockOwned(accountId, profileId);
            attach(camera, row, profileId);
        } else if (!profileId.equals(row.profileId())) {
            throw new ApiException(HttpStatus.CONFLICT, "Cảnh báo đã liên kết hồ sơ.");
        }
        return view(accountId, camera, get(id, false));
    }

    @Transactional
    public Alert check(UUID accountId, UUID id, CheckResult body) {
        Camera camera = lockAccessible(accountId, id);
        Stored row = get(id, true);
        if (row.profileId() == null) {
            if (!camera.getOwnerId().equals(accountId)) throw ApiException.notFound();
        } else {
            profiles.lockAccessible(accountId, row.profileId());
        }
        db.update("UPDATE camera_ai_alerts SET checked_at=?, checked_by=?, check_result=? WHERE id=?",
                Timestamp.from(clock.instant()), accountId, body.result().strip(), id);
        return view(accountId, camera, get(id, false));
    }

    private static boolean matchesScope(Camera camera, UUID profile) {
        return camera.getProfileId() == null || camera.getProfileId().equals(profile);
    }

    private Camera lockAccessible(UUID accountId, UUID id) {
        UUID cameraId = get(id, false).cameraId();
        cameras.lockById(cameraId).orElseThrow(ApiException::notFound);
        return streaming.requireViewer(accountId, cameraId);
    }

    private void attach(Camera camera, Stored row, UUID profileId) {
        var request = new IncidentDtos.Request(title(row.kind()), CareIncident.Type.valueOf(row.kind().name()),
                "Cảnh báo từ giám sát camera. Vui lòng kiểm tra tình trạng thực tế.",
                row.occurredAt(), camera.getName(), true, null, null, null, CareIncident.Source.SYSTEM);
        var incident = incidents.recordSystem(profileId, request);
        db.update("UPDATE camera_ai_alerts SET incident_id=? WHERE id=?", incident.id(), row.id());
        if (row.acknowledgedAt() != null) incidents.acknowledge(camera.getOwnerId(), profileId, incident.id());
        if (row.continuedAt() != null) incidents.noteSystemContinuation(profileId, incident.id(),
                "Camera ghi nhận tiếp diễn: nghi ngờ nằm bất động.");
    }

    private Alert view(UUID accountId, Camera camera, Stored row) {
        CareProfile profile = row.profileId() == null ? null : profileRepository.findById(row.profileId())
                .filter(found -> profiles.isCaregiver(found, accountId)).orElse(null);
        boolean owner = camera.getOwnerId().equals(accountId);
        boolean allowed = profile != null || (owner && row.incidentId() == null);
        Instant acknowledged = profile == null ? row.acknowledgedAt() : row.incidentAcknowledgedAt();
        String status = profile == null ? (acknowledged == null ? "OPEN" : "ACKNOWLEDGED") : row.incidentStatus();
        return new Alert(row.id(), camera.getId(), camera.getName(), row.kind(), row.occurredAt(), row.continuedAt(),
                json.readValue(row.evidence(), Evidence.class),
                row.continuation() == null ? null : json.readValue(row.continuation(), Evidence.class),
                profile == null ? null : profile.getId(), profile == null ? null : profile.getFullName(),
                profile == null ? null : row.incidentId(), status, acknowledged,
                allowed ? voice.list(row.id()) : List.of(),
                "OPEN".equals(status) && allowed, owner && row.incidentId() == null,
                allowed ? row.voiceState() : null, allowed ? row.checkedAt() : null,
                allowed ? row.checkResult() : null, allowed);
    }

    private Stored get(UUID id, boolean lock) {
        if (lock) db.queryForList("SELECT id FROM camera_ai_alerts WHERE id=? FOR UPDATE", UUID.class, id);
        return db.query("""
                SELECT a.*, i.profile_id, i.status AS incident_status, i.acknowledged_at AS incident_acknowledged_at
                FROM camera_ai_alerts a LEFT JOIN care_incidents i ON i.id=a.incident_id
                WHERE a.id=?
                """, MonitorAlerts::map, id).stream().findFirst().orElseThrow(ApiException::notFound);
    }

    private static Stored map(ResultSet rs, int row) throws SQLException {
        return new Stored(rs.getObject("id", UUID.class), rs.getObject("camera_id", UUID.class),
                rs.getObject("track_id", UUID.class), Kind.valueOf(rs.getString("kind")), instant(rs, "occurred_at"),
                instant(rs, "continued_at"), rs.getString("evidence"), rs.getString("continuation_evidence"),
                rs.getObject("incident_id", UUID.class), rs.getObject("profile_id", UUID.class),
                instant(rs, "acknowledged_at"), rs.getString("incident_status"), instant(rs, "incident_acknowledged_at"),
                rs.getString("voice_state"), instant(rs, "checked_at"), rs.getString("check_result"));
    }

    private static Instant instant(ResultSet rs, String field) throws SQLException {
        Timestamp value = rs.getTimestamp(field);
        return value == null ? null : value.toInstant();
    }

    private static String title(Kind kind) {
        return kind == Kind.FALL ? "Nghi ngờ té ngã" : "Nghi ngờ nằm bất động";
    }
}

