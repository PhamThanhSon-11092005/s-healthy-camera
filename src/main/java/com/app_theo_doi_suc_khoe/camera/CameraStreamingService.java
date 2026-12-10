package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.auth.UserAccountRepository;
import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.sharing.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class CameraStreamingService {
    private final CameraRepository cameras;
    private final ProfileAccessService access;
    private final ProfileCaregiverRepository caregivers;
    private final UserAccountRepository users;
    private final JdbcTemplate db;
    private final MediaMtxClient media;
    private final Clock clock;
    @Value("${app.streaming.session-seconds:300}") private long ttl;
    @Value("${app.streaming.max-sessions-per-camera:4}") private int maxSessions;
    public record Status(String state,Instant checkedAt,String error) {}
    public record Viewer(UUID userId, String fullName, String email) {}
    public record Session(UUID id,String streamToken,Instant expiresAt,String playlist) {
        @Override public String toString(){return "StreamSession[redacted]";}
    }
    private Camera view(UUID user, Camera c) {
        if (c.getOwnerId().equals(user)) return c;
        if (c.getProfileId() != null) access.requireAccessible(user, c.getProfileId());
        if (db.queryForObject("SELECT COUNT(*) FROM camera_view_grants WHERE camera_id=? AND user_id=?",
                Integer.class, c.getId(), user) == 0) {
            if (c.getProfileId() == null) throw ApiException.notFound();
            throw new ApiException(HttpStatus.FORBIDDEN, "CAMERA_VIEW permission required.");
        }
        return c;
    }
    private Camera view(UUID user, UUID id) {
        return view(user, cameras.findById(id).orElseThrow(ApiException::notFound));
    }
    public Camera requireViewer(UUID user, UUID id) {
        return view(user, id);
    }
    private Camera lockOwned(UUID owner, UUID id) {
        return cameras.lockById(id).filter(c -> c.getOwnerId().equals(owner)).orElseThrow(ApiException::notFound);
    }
    public List<CameraDtos.CameraResponse> list(UUID user) {
        return cameras.findAll().stream().filter(c -> {
            try {view(user,c);return true;}catch(ApiException e){return false;}
        }).sorted(Comparator.comparing(Camera::getCreatedAt).reversed())
                .map(CameraDtos.CameraResponse::from).toList();
    }
    public List<Viewer> viewers(UUID owner, UUID id) {
        cameras.findByIdAndOwnerId(id, owner).orElseThrow(ApiException::notFound);
        return db.query("""
                SELECT u.id, u.full_name, u.email FROM camera_view_grants g
                JOIN users u ON u.id=g.user_id WHERE g.camera_id=? ORDER BY u.full_name, u.id
                """, (rs, row) -> new Viewer(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getString("email")), id);
    }
    @Transactional
    public void grantByEmail(UUID owner, UUID id, String email) {
        Camera camera = lockOwned(owner, id);
        UUID user = users.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                .map(account -> account.getId()).orElseThrow(ApiException::notFound);
        changeGrant(camera, user, true);
    }
    @Transactional
    public void grant(UUID owner,UUID id,UUID user,boolean enabled) {
        changeGrant(lockOwned(owner, id), user, enabled);
    }
    private void changeGrant(Camera camera, UUID user, boolean enabled) {
        if (enabled && camera.getOwnerId().equals(user)) throw ApiException.badRequest("Chủ camera đã có quyền xem.");
        if (enabled && (camera.getProfileId() == null ? !users.existsById(user)
                : !caregivers.existsByProfileIdAndUserId(camera.getProfileId(), user))) {
            throw ApiException.notFound();
        }
        UUID id = camera.getId();
        db.update("DELETE FROM camera_view_grants WHERE camera_id=? AND user_id=?", id, user);
        // Reissuing a grant also invalidates earlier stream credentials.
        db.update("UPDATE camera_stream_sessions SET ended_at=? WHERE camera_id=? AND user_id=? AND ended_at IS NULL", now(), id, user);
        if (enabled) db.update("INSERT INTO camera_view_grants(camera_id,user_id,legacy_profile_id) VALUES (?,?,?)",
                id, user, camera.getProfileId());
    }
    public Status status(UUID user,UUID id) {
        Camera c=view(user,id);
        return db.queryForObject("SELECT connection_status,last_checked_at,connection_error FROM cameras WHERE id=?",
                (rs,n)->new Status(c.isEnabled()?rs.getString(1):"DISABLED",rs.getTimestamp(2)==null?null:rs.getTimestamp(2).toInstant(),rs.getString(3)),id);
    }
    void state(UUID id,String status,String error) {
        db.update("UPDATE cameras SET connection_status=?, last_checked_at=?, connection_error=? WHERE id=?",status,now(),error,id);
    }
    @Transactional
    public Status check(UUID owner,UUID id) {
        Camera c=lockOwned(owner,id);
        if(!c.isEnabled()) {state(id,"DISABLED",null);return status(owner,id);}
        state(id,"CONNECTING",null);
        try {media.configure(c);media.read(id,"index.m3u8");state(id,"ONLINE",null);}
        catch(ApiException e) {state(id,e.getStatus()==HttpStatus.BAD_GATEWAY?"OFFLINE":"ERROR",e.getMessage());}
        return status(owner,id);
    }
    @Transactional
    public Session start(UUID user,UUID id) {
        Camera c=view(user,cameras.lockById(id).orElseThrow(ApiException::notFound));
        if(!c.isEnabled()) throw new ApiException(HttpStatus.CONFLICT,"Camera is disabled.");
        int count=db.queryForObject("SELECT COUNT(*) FROM camera_stream_sessions WHERE camera_id=? AND ended_at IS NULL AND expires_at>?",Integer.class,id,now());
        if(count>=maxSessions) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"Camera session limit reached.");
        // Validate and configure only the saved, authorized source; do not trust request URLs.
        media.configure(c);
        byte[] random=new byte[32];new SecureRandom().nextBytes(random);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        UUID sid=UUID.randomUUID();Instant expires=clock.instant().plusSeconds(Math.max(10,Math.min(ttl,900)));
        db.update("INSERT INTO camera_stream_sessions(id,camera_id,user_id,token_hash,source_version,started_at,expires_at) VALUES (?,?,?,?,?,?,?)",
                sid,id,user,hash(token),hash(c.getStreamUrlEncrypted()),now(),Timestamp.from(expires));
        return new Session(sid,token,expires,"/api/v1/cameras/"+id+"/stream-sessions/"+sid+"/hls/index.m3u8");
    }
    public MediaMtxClient.Media read(UUID user,UUID camera,UUID session,String token,String file) {
        requireSession(user, camera, session, token);
        try {var result=media.read(camera,file);state(camera,"ONLINE",null);return result;}
        catch(ApiException e){state(camera,e.getStatus()==HttpStatus.BAD_GATEWAY?"OFFLINE":"ERROR",e.getMessage());throw e;}
    }
    Camera requireSession(UUID user, UUID camera, UUID session, String token) {
        Camera c=view(user,camera);
        if(!c.isEnabled()) throw new ApiException(HttpStatus.GONE,"Camera disabled.");
        Integer valid=db.queryForObject("SELECT COUNT(*) FROM camera_stream_sessions WHERE id=? AND camera_id=? AND user_id=? AND token_hash=? AND source_version=? AND ended_at IS NULL AND expires_at>?",
                Integer.class,session,camera,user,hash(token),hash(c.getStreamUrlEncrypted()),now());
        if(valid!=1) throw new ApiException(HttpStatus.GONE,"Stream session ended or expired.");
        return c;
    }
    @Transactional
    public void stop(UUID user,UUID camera,UUID session) {
        // A viewer may close their own session even after sharing has been revoked.
        int found=db.queryForObject("SELECT COUNT(*) FROM camera_stream_sessions WHERE id=? AND camera_id=? AND user_id=?",Integer.class,session,camera,user);
        if(found==0) throw ApiException.notFound();
        db.update("UPDATE camera_stream_sessions SET ended_at=COALESCE(ended_at,?) WHERE id=?",now(),session);
    }
    @Scheduled(fixedDelayString="${app.streaming.cleanup-delay:PT10S}")
    @Transactional
    public void cleanup() {
        // Also invalidate revoked profile membership, disabled cameras and changed encrypted sources.
        for (UUID cameraId : db.queryForList("SELECT id FROM cameras ORDER BY id", UUID.class)) {
            var camera = cameras.lockById(cameraId).orElse(null);
            if (camera == null) continue;
            db.update("""
                    UPDATE camera_stream_sessions SET ended_at=?
                    WHERE camera_id=? AND ended_at IS NULL AND (expires_at<=? OR (user_id<>? AND NOT EXISTS (
                        SELECT 1 FROM camera_view_grants g
                        WHERE g.camera_id=camera_stream_sessions.camera_id AND g.user_id=camera_stream_sessions.user_id
                    )))
                    """, now(), cameraId, now(), camera.getOwnerId());
            int count = db.queryForObject("SELECT COUNT(*) FROM camera_stream_sessions WHERE camera_id=? AND ended_at IS NULL",
                    Integer.class, cameraId);
            boolean monitored = Boolean.TRUE.equals(db.queryForObject("""
                    SELECT COUNT(*) > 0 FROM cameras
                    WHERE id=? AND enabled=TRUE AND monitor_until>? AND monitor_replay=FALSE
                    """, Boolean.class, cameraId, now()));
            if (count == 0 && !monitored) try { media.remove(cameraId); } catch (ApiException ignored) { /* retry next tick */ }
        }
    }
    private Timestamp now(){return Timestamp.from(clock.instant());}
    static String hash(String s) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
