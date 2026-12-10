package com.app_theo_doi_suc_khoe.notification;

import com.app_theo_doi_suc_khoe.auth.AccountPrincipal;
import com.app_theo_doi_suc_khoe.auth.AuthService;
import com.app_theo_doi_suc_khoe.camera.CameraSecretCipher;
import com.app_theo_doi_suc_khoe.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;

@Service
class BrowserPush {
    private static final Set<CareNotification.Kind> KINDS = Set.of(CareNotification.Kind.SOS_REQUESTED,
            CareNotification.Kind.SOS_ACKNOWLEDGED, CareNotification.Kind.INCIDENT_OPENED,
            CareNotification.Kind.INCIDENT_STATUS_CHANGED, CareNotification.Kind.MEDICATION_DUE,
            CareNotification.Kind.APPOINTMENT_DUE, CareNotification.Kind.CAMERA_AI_ALERT);
    private final JdbcTemplate db;
    private final CameraSecretCipher cipher;
    private final BrowserPushTransport transport;
    private final Clock clock;
    @Value("${app.push.mode:off}") private String mode;

    BrowserPush(JdbcTemplate db, CameraSecretCipher cipher, BrowserPushTransport transport, Clock clock) {
        this.db = db;
        this.cipher = cipher;
        this.transport = transport;
        this.clock = clock;
    }

    record Settings(boolean available, boolean subscribed, String mode, String publicKey) {}
    private record Job(UUID notification, UUID subscription, int attempt) {}

    Settings settings(AccountPrincipal account) {
        boolean available = enabled();
        var found = db.queryForList("SELECT id FROM browser_push_subscriptions WHERE session_hash=? AND user_id=?",
                UUID.class, account.tokenHash(), account.userId());
        return new Settings(available, !found.isEmpty(), available ? mode : "off",
                available ? transport.publicKey() : null);
    }

    @Transactional
    public void register(AccountPrincipal account, String endpoint) {
        if (!enabled()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Web Push chưa được bật.");
        BrowserPushTransport.destination(endpoint);
        var session = db.queryForList("""
                SELECT id FROM auth_sessions WHERE token_hash=? AND user_id=? AND expires_at>? FOR UPDATE
                """, UUID.class, account.tokenHash(), account.userId(), now());
        if (session.isEmpty()) throw new ApiException(HttpStatus.UNAUTHORIZED, "Phiên đã hết hạn.");
        String hash = AuthService.hashToken(endpoint);
        if (!db.queryForList("SELECT id FROM browser_push_subscriptions WHERE session_hash=? AND endpoint_hash=?",
                UUID.class, account.tokenHash(), hash).isEmpty()) return;
        db.update("DELETE FROM browser_push_subscriptions WHERE session_hash=? OR endpoint_hash=?", account.tokenHash(), hash);
        UUID id = UUID.randomUUID();
        db.update("""
                INSERT INTO browser_push_subscriptions(id, session_hash, user_id, endpoint_hash, endpoint_encrypted)
                VALUES (?, ?, ?, ?, ?)
                """, id, account.tokenHash(), account.userId(), hash, cipher.encrypt(endpoint, context(id)));
    }

    void unsubscribe(AccountPrincipal account) {
        db.update("DELETE FROM browser_push_subscriptions WHERE session_hash=? AND user_id=?", account.tokenHash(), account.userId());
    }

    boolean handles(CareNotification.Kind kind) { return enabled() && KINDS.contains(kind); }

    void enqueue(CareNotification notification) {
        db.update("""
                INSERT INTO browser_push_deliveries(notification_id, subscription_id, status, due_at)
                SELECT ?, s.id, 'QUEUED', ? FROM browser_push_subscriptions s
                JOIN auth_sessions a ON a.token_hash=s.session_hash
                WHERE s.user_id=? AND a.expires_at>?
                """, notification.getId(), now(), notification.getRecipientId(), now());
    }

    @Scheduled(fixedDelayString="${app.push.delay:PT5S}", scheduler="deliveryScheduler")
    public void process() {
        if (!enabled()) return;
        // A worker may have stopped after claiming a job. Retry within the existing
        // attempt limit. The transport uses a stable Topic for the notification.
        db.update("""
                UPDATE browser_push_deliveries
                SET status=CASE WHEN attempt<3 THEN 'QUEUED' ELSE 'FAILED' END, due_at=?
                WHERE status='SENDING' AND due_at<?
                """, now(), Timestamp.from(clock.instant().minusSeconds(90)));
        db.update("DELETE FROM browser_push_deliveries WHERE status IN ('DONE', 'FAILED') AND due_at<?",
                Timestamp.from(clock.instant().minusSeconds(7 * 86_400L)));
        final var jobs = db.query("""
                SELECT notification_id, subscription_id, attempt FROM browser_push_deliveries
                WHERE status='QUEUED' AND due_at<=? ORDER BY due_at LIMIT 15
                """, (row, index) -> new Job(row.getObject(1, UUID.class), row.getObject(2, UUID.class), row.getInt(3)), now());
        jobs.forEach(this::deliver);
    }

    private void deliver(Job job) {
        int claimed = db.update("""
                UPDATE browser_push_deliveries SET status='SENDING', attempt=attempt+1, due_at=?
                WHERE notification_id=? AND subscription_id=? AND status='QUEUED' AND attempt=?
                """, now(), job.notification(), job.subscription(), job.attempt());
        if (claimed != 1) return;
        var endpoints = db.queryForList("""
                SELECT s.endpoint_encrypted FROM browser_push_subscriptions s
                JOIN auth_sessions a ON a.token_hash=s.session_hash
                JOIN care_notifications n ON n.id=? AND n.recipient_id=s.user_id
                WHERE s.id=? AND a.expires_at>? AND n.read_at IS NULL
                """, String.class, job.notification(), job.subscription(), now());
        if (endpoints.isEmpty()) { finish(job, "DONE", 0); return; }
        if ("mock".equals(mode)) { finish(job, "DONE", 0); return; }
        try {
            int status = transport.send(cipher.decrypt(endpoints.getFirst(), context(job.subscription())), job.notification());
            if (status == 404 || status == 410) {
                db.update("DELETE FROM browser_push_subscriptions WHERE id=?", job.subscription());
            } else if (status >= 200 && status < 300) {
                finish(job, "DONE", 0);
            } else if (status == 429 || status >= 500) {
                retry(job);
            } else finish(job, "FAILED", 0);
        } catch (IOException error) {
            retry(job);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            retry(job);
        } catch (GeneralSecurityException | IllegalArgumentException | ApiException error) {
            finish(job, "FAILED", 0);
        }
    }

    private void retry(Job job) {
        if (job.attempt() < 2) finish(job, "QUEUED", 15L * (job.attempt() + 1));
        else finish(job, "FAILED", 0);
    }

    private void finish(Job job, String status, long delay) {
        db.update("""
                UPDATE browser_push_deliveries SET status=?, due_at=?
                WHERE notification_id=? AND subscription_id=? AND status='SENDING' AND attempt=?
                """, status, Timestamp.from(clock.instant().plusSeconds(delay)),
                job.notification(), job.subscription(), job.attempt() + 1);
    }

    private boolean enabled() { return "mock".equals(mode) || ("webpush".equals(mode) && transport.configured()); }
    private Timestamp now() { return Timestamp.from(clock.instant()); }
    private static String context(UUID id) { return id + ":browser-push"; }
}

