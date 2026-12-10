package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class CameraWebRtc {
    private final CameraRepository cameras;
    private final CameraStreamingService streaming;
    private final MediaMtxClient media;
    private final JdbcTemplate db;
    private final Clock clock;

    private record Peer(UUID cameraId, UUID streamId, UUID secret) {}

    @Transactional
    public String open(AccountPrincipal account, UUID cameraId, UUID streamId, String token, String offer) {
        cameras.lockById(cameraId).orElseThrow(ApiException::notFound);
        streaming.requireSession(account.userId(), cameraId, streamId, token);
        if (!offer.startsWith("v=0") || !offer.contains("\nm=video ") || offer.contains("\nm=application ")) {
            throw ApiException.badRequest("Yêu cầu WebRTC không hợp lệ.");
        }
        if (db.queryForObject("SELECT COUNT(*) FROM camera_webrtc_peers WHERE stream_id=?", Integer.class, streamId) != 0) {
            throw new ApiException(HttpStatus.CONFLICT, "Phiên WebRTC đã tồn tại.");
        }
        // MediaMTX accepts the incoming ICE checks and learns the browser address.
        // Do not let a viewer's SDP instruct the media server to probe other hosts.
        String receiveOffer = offer.replaceAll("(?m)^a=candidate:[^\\r\\n]*(?:\\r?\\n|\\z)", "");
        var peer = media.openWebRtc(cameraId, receiveOffer);
        db.update("INSERT INTO camera_webrtc_peers(stream_id,camera_id,login_token_hash,peer_secret) VALUES (?,?,?,?)",
                streamId, cameraId, account.tokenHash(), peer.secret());
        streaming.state(cameraId, "ONLINE", null);
        return peer.answer();
    }

    public void close(AccountPrincipal account, UUID cameraId, UUID streamId) {
        db.update("UPDATE camera_webrtc_peers SET closing=TRUE WHERE stream_id=? AND camera_id=? AND login_token_hash=?",
                streamId, cameraId, account.tokenHash());
        db.query("""
                SELECT camera_id,stream_id,peer_secret FROM camera_webrtc_peers
                WHERE stream_id=? AND camera_id=? AND login_token_hash=? AND closing=TRUE
                """, (row, index) -> new Peer(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getObject(3, UUID.class)), streamId, cameraId, account.tokenHash()).forEach(this::reap);
    }

    @Scheduled(fixedDelayString = "${app.streaming.webrtc-cleanup-delay:PT2S}", scheduler = "webRtcScheduler")
    public void cleanup() {
        Timestamp now = Timestamp.from(clock.instant());
        db.query("""
                SELECT p.camera_id,p.stream_id,p.peer_secret FROM camera_webrtc_peers p
                LEFT JOIN camera_stream_sessions s ON s.id=p.stream_id
                LEFT JOIN cameras c ON c.id=p.camera_id
                WHERE p.closing=TRUE OR s.id IS NULL OR s.ended_at IS NOT NULL OR s.expires_at<=?
                OR c.id IS NULL OR c.enabled=FALSE
                OR NOT EXISTS (SELECT 1 FROM auth_sessions a WHERE a.token_hash=p.login_token_hash
                               AND a.user_id=s.user_id AND a.expires_at>?)
                OR (c.owner_id<>s.user_id AND (
                    NOT EXISTS (SELECT 1 FROM camera_view_grants g WHERE g.camera_id=c.id AND g.user_id=s.user_id)
                    OR (c.profile_id IS NOT NULL AND NOT EXISTS (
                        SELECT 1 FROM profile_caregivers g WHERE g.profile_id=c.profile_id AND g.user_id=s.user_id
                    ))
                ))
                """, (row, index) -> new Peer(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getObject(3, UUID.class)), now, now).forEach(this::reap);
    }

    private void reap(Peer peer) {
        try {
            media.closeWebRtc(peer.cameraId(), peer.secret());
            db.update("DELETE FROM camera_webrtc_peers WHERE stream_id=? AND peer_secret=?", peer.streamId(), peer.secret());
        } catch (ApiException retryLater) {
            // Keep the peer record so a failed disconnect can be retried.
        }
    }
}
