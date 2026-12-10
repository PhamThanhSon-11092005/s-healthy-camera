package com.app_theo_doi_suc_khoe.monitor;

import com.app_theo_doi_suc_khoe.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.MultiValueMap;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class MonitorVoice {
    private final JdbcTemplate db;
    private final Clock clock;
    private final MockVoice mock;
    private final TwilioVoice twilio;
    private final PlatformTransactionManager transactions;
    @Value("${app.monitor.voice-mode:mock}") private String mode;
    @Value("${app.monitor.call-timeout:PT90S}") private Duration timeout;
    @Value("${app.monitor.max-call-attempts:0}") private int maxAttempts;

    private record Attempt(UUID id, UUID alertId, int number) {}
    private record Destination(UUID id, String name, String phone) {}
    private record Context(String camera, String person, String kind, Instant time) {}
    private record Pending(UUID id, UUID alertId, int number, UUID contactId, String phone, String message) {
        @Override public String toString() { return "PendingVoiceCall[redacted]"; }
    }

    List<MonitorDtos.Call> list(UUID alertId) {
        return db.query("""
                SELECT id, attempt, status, confirmed_at, provider, provider_state, contact_name,
                    queued_at, submitted_at, finished_at FROM camera_ai_calls WHERE alert_id=? ORDER BY attempt
                """, (rs, row) -> new MonitorDtos.Call(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3),
                instant(rs, 4), rs.getString(5), rs.getString(6), rs.getString(7), instant(rs, 8), instant(rs, 9),
                instant(rs, 10)), alertId);
    }

    void start(UUID alertId) {
        queue(alertId, 1);
    }

    private void queue(UUID alertId, int attempt) {
        VoiceProvider provider = mockEnabled() ? mock : twilioEnabled() ? twilio : null;
        if (maxAttempts > 0 && attempt > maxAttempts) { state(alertId, "UNREACHABLE"); return; }
        var used = db.queryForList("SELECT phone FROM camera_ai_calls WHERE alert_id=?", String.class, alertId);
        Destination next = eligible(alertId).stream().filter(destination -> !used.contains(destination.phone()))
                .findFirst().orElse(null);
        if (next == null) { state(alertId, attempt == 1 ? "NO_CONTACT" : "UNREACHABLE"); return; }
        if (provider == null) { state(alertId, "PROVIDER_UNAVAILABLE"); return; }
        Context details = db.queryForObject("""
                SELECT c.name, p.full_name, a.kind, a.occurred_at FROM camera_ai_alerts a
                JOIN cameras c ON c.id=a.camera_id LEFT JOIN care_profiles p ON p.id=a.identified_profile_id
                WHERE a.id=?
                """, (rs, row) -> new Context(rs.getString(1), rs.getString(2), rs.getString(3), instant(rs, 4)), alertId);
        if (!provider.allows(details.kind())) { state(alertId, "EVENT_DISABLED"); return; }
        Timestamp now = Timestamp.from(clock.instant());
        // External calls are dispatched after this transaction commits.
        db.update("""
                INSERT INTO camera_ai_calls(id, alert_id, contact_id, contact_name, attempt, phone, message,
                    status, expires_at, provider, provider_state, queued_at, submitted_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'AWAITING_DIGIT', ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), alertId, next.id(), next.name(), attempt, next.phone(), message(details),
                Timestamp.from(now.toInstant().plus(timeout)), provider.name(), provider.initialState(), now,
                provider == mock ? now : null);
        state(alertId, "PENDING");
    }

    private List<Destination> eligible(UUID alertId) {
        return db.query("""
                SELECT e.id, e.full_name, e.phone FROM camera_ai_alerts a JOIN cameras c ON c.id=a.camera_id
                JOIN care_profiles p ON p.owner_id=c.owner_id JOIN emergency_contacts e ON e.profile_id=p.id
                WHERE a.id=? AND e.voice_consent=TRUE AND (
                    e.profile_id=a.identified_profile_id OR (a.identified_profile_id IS NULL AND e.camera_fallback=TRUE
                    AND (a.scope_profile_id IS NULL OR a.scope_profile_id=e.profile_id)))
                ORDER BY e.priority, e.created_at, e.id
                """, (rs, row) -> new Destination(rs.getObject(1, UUID.class), rs.getString(2), phone(rs.getString(3))),
                alertId).stream().filter(destination -> !destination.phone().isEmpty()).toList();
    }

    private void state(UUID alertId, String state) {
        db.update("UPDATE camera_ai_alerts SET voice_state=? WHERE id=?", state, alertId);
    }

    private static String message(Context details) {
        var time = details.time().atZone(ZoneId.of("Asia/Ho_Chi_Minh"));
        String at = time.getHour() + " giờ " + time.getMinute() + " phút";
        String subject = details.person() == null ? "một người" : details.person();
        String cameraLabel = details.camera().replaceFirst("(?iu)^camera\\s+", "");
        String location = details.person() == null ? cameraLabel : details.person();
        String event = "FALL".equals(details.kind()) ? "té ngã" : "nằm bất động";
        return "Đây là cảnh báo tự động từ S-Healthy. Camera " + cameraLabel + " phát hiện " + subject
                + " có dấu hiệu " + event + " lúc " + at + ". Vui lòng kiểm tra " + location
                + " ngay. Bấm phím 1 để xác nhận bạn đã nhận cảnh báo.";
    }

    @Transactional
    public void callback(UUID id, String digit, String signature) {
        if (!mockEnabled()) throw ApiException.notFound();
        mock.verify(id, digit, signature);
        Attempt call = db.query("SELECT id, alert_id, attempt FROM camera_ai_calls WHERE id=? AND provider='mock'",
                MonitorVoice::attempt, id).stream().findFirst().orElseThrow(ApiException::notFound);
        finish(call, "1".equals(digit));
    }

    @Scheduled(fixedDelayString="${app.monitor.call-delay:PT5S}")
    @Transactional
    public void expireCalls() {
        if (!mockEnabled() && !twilioEnabled()) return;
        Timestamp now = Timestamp.from(clock.instant());
        if (twilioEnabled()) {
            var uncertain = db.query("""
                    SELECT id, alert_id, attempt FROM camera_ai_calls
                    WHERE provider='twilio' AND provider_state IN ('IN_FLIGHT','UNKNOWN')
                    AND status='AWAITING_DIGIT' AND expires_at<=? ORDER BY expires_at, id LIMIT 25
                    """, MonitorVoice::attempt, now);
            uncertain.forEach(call -> expireUnknown(call, now));
        }
        var pending = db.query("""
                SELECT id, alert_id, attempt FROM camera_ai_calls
                WHERE status='AWAITING_DIGIT' AND provider=? AND provider_state IN ('MOCK','SENT','QUEUED')
                AND expires_at<=? ORDER BY expires_at, id LIMIT 25
                """, MonitorVoice::attempt, mode, now);
        pending.forEach(call -> finish(call, false));
    }

    private void expireUnknown(Attempt call, Timestamp now) {
        if (!lockAlert(call.alertId())) return;
        int changed = db.update("""
                UPDATE camera_ai_calls SET status='CANCELLED', provider_state='UNKNOWN', finished_at=?
                WHERE id=? AND status='AWAITING_DIGIT' AND provider_state IN ('IN_FLIGHT','UNKNOWN') AND expires_at<=?
                """, now, call.id(), now);
        if (changed == 1 && !isConfirmed(call.alertId())) state(call.alertId(), "PROVIDER_UNKNOWN");
    }

    @Scheduled(fixedDelayString="${app.monitor.voice-dispatch-delay:PT3S}", scheduler="deliveryScheduler")
    public void dispatch() {
        if (!twilioEnabled()) return;
        var pending = db.query("""
                SELECT p.id, p.alert_id, p.attempt, p.contact_id, p.phone, p.message FROM camera_ai_calls p
                WHERE p.provider='twilio' AND p.provider_state='QUEUED' AND p.status='AWAITING_DIGIT'
                AND p.expires_at>? ORDER BY p.expires_at, p.id LIMIT 10
                """, (row, index) -> new Pending(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getInt(3), row.getObject(4, UUID.class), row.getString(5), row.getString(6)), Timestamp.from(clock.instant()));
        for (Pending call : pending) {
            if (Thread.currentThread().isInterrupted()) return;
            dispatch(call);
        }
    }

    private void dispatch(Pending call) {
        if (!Boolean.TRUE.equals(new TransactionTemplate(transactions).execute(status -> claim(call)))) return;
        try {
            TwilioVoice.Submission result = twilio.create(call.id(), call.phone(), call.message());
            if (result.rejected()) {
                new TransactionTemplate(transactions).executeWithoutResult(status -> {
                    if (lockAlert(call.alertId()) && db.update("""
                            UPDATE camera_ai_calls SET provider_state='REJECTED'
                            WHERE id=? AND provider_state='IN_FLIGHT' AND status='AWAITING_DIGIT'
                            """, call.id()) == 1) {
                        finish(new Attempt(call.id(), call.alertId(), call.number()), false);
                    }
                });
            } else if (result.sid() != null) {
                db.update("""
                        UPDATE camera_ai_calls SET provider_call_sid=?, provider_state='SENT'
                        WHERE id=? AND provider_state='IN_FLIGHT'
                        """, result.sid(), call.id());
            } else markUnknown(call.id());
        } catch (IOException | RuntimeException error) {
            markUnknown(call.id());
        } catch (InterruptedException error) {
            markUnknown(call.id());
            Thread.currentThread().interrupt();
        }
    }

    private boolean claim(Pending call) {
        if (!lockAlert(call.alertId())) return false;
        Timestamp now = Timestamp.from(clock.instant());
        boolean permitted = eligible(call.alertId()).stream().anyMatch(contact -> contact.id().equals(call.contactId())
                && contact.phone().equals(call.phone()));
        if (!permitted) {
            int removed = db.update("""
                    UPDATE camera_ai_calls SET status='CANCELLED', finished_at=?
                    WHERE id=? AND provider_state='QUEUED' AND status='AWAITING_DIGIT'
                    """, now, call.id());
            if (removed == 1) queue(call.alertId(), call.number() + 1);
            return false;
        }
        return db.update("""
                    UPDATE camera_ai_calls SET provider_state='IN_FLIGHT', submitted_at=?, expires_at=?
                WHERE id=? AND provider_state='QUEUED' AND status='AWAITING_DIGIT' AND expires_at>?
                """, now, Timestamp.from(now.toInstant().plus(timeout)), call.id(), now) == 1;
    }

    private void markUnknown(UUID id) {
        db.update("UPDATE camera_ai_calls SET provider_state='UNKNOWN' WHERE id=? AND provider_state='IN_FLIGHT'", id);
    }

    @Transactional
    public void twilioCallback(UUID id, TwilioVoice.Callback callback, String signature, MultiValueMap<String, String> form) {
        if (!twilioEnabled()) throw ApiException.notFound();
        twilio.verify(id, callback, form, signature);
        Attempt call = db.query("SELECT id, alert_id, attempt FROM camera_ai_calls WHERE id=? AND provider='twilio'",
                MonitorVoice::attempt, id).stream().findFirst().orElseThrow(ApiException::notFound);
        if (!lockAlert(call.alertId())) return;
        String sid = form.getFirst("CallSid");
        if (db.update("""
                UPDATE camera_ai_calls SET provider_state='SENT', provider_call_sid=?
                WHERE id=? AND provider_state IN ('IN_FLIGHT','UNKNOWN','SENT')
                AND (provider_call_sid IS NULL OR provider_call_sid=?)
                """, sid, id, sid) != 1) return;
        if (callback == TwilioVoice.Callback.DIGIT) {
            if ("1".equals(form.getFirst("Digits"))) finish(call, true);
            else finish(call, false);
            return;
        }
        String status = form.getFirst("CallStatus");
        if (status == null) return;
        if (Set.of("busy", "failed", "no-answer", "canceled").contains(status)) finish(call, false);
        if ("completed".equals(status)) {
            Timestamp grace = Timestamp.from(clock.instant().plusSeconds(12));
            int resumed = db.update("""
                    UPDATE camera_ai_calls SET status='AWAITING_DIGIT', expires_at=?, finished_at=NULL
                    WHERE id=? AND status='CANCELLED' AND EXISTS (
                    SELECT 1 FROM camera_ai_alerts a WHERE a.id=? AND a.voice_state='PROVIDER_UNKNOWN')
                    """, grace, id, call.alertId());
            if (resumed == 1) state(call.alertId(), "PENDING");
            db.update("UPDATE camera_ai_calls SET expires_at=? WHERE id=? AND expires_at>? AND status='AWAITING_DIGIT'",
                    grace, id, grace);
        }
    }

    private void finish(Attempt call, boolean confirmed) {
        if (!lockAlert(call.alertId())) return;
        Timestamp now = Timestamp.from(clock.instant());
        if (confirmed) {
            int changed = db.update("""
                    UPDATE camera_ai_calls SET status='COMPLETED', confirmed_at=?, finished_at=?
                    WHERE id=? AND (status IN ('AWAITING_DIGIT','NO_RESPONSE') OR (status='CANCELLED'
                    AND EXISTS (SELECT 1 FROM camera_ai_alerts a WHERE a.id=? AND a.voice_state='PROVIDER_UNKNOWN')))
                    AND NOT EXISTS (SELECT 1 FROM camera_ai_calls c WHERE c.alert_id=? AND c.status='COMPLETED')
                    """, now, now, call.id(), call.alertId(), call.alertId());
            if (changed == 1) {
                db.update("""
                        UPDATE camera_ai_calls SET status='CANCELLED', finished_at=?
                        WHERE alert_id=? AND status='AWAITING_DIGIT' AND provider_state IN ('QUEUED','MOCK')
                        """, now, call.alertId());
                state(call.alertId(), "CONFIRMED");
            }
            return;
        }
        int changed = db.update("""
                UPDATE camera_ai_calls SET status='NO_RESPONSE', finished_at=? WHERE id=? AND (status='AWAITING_DIGIT'
                OR (status='CANCELLED' AND provider_state='SENT'
                AND EXISTS (SELECT 1 FROM camera_ai_alerts a WHERE a.id=? AND a.voice_state='PROVIDER_UNKNOWN')))
                """, now, call.id(), call.alertId());
        if (changed == 1 && !isConfirmed(call.alertId())) queue(call.alertId(), call.number() + 1);
    }

    private boolean lockAlert(UUID alertId) {
        return !db.queryForList("SELECT id FROM camera_ai_alerts WHERE id=? FOR UPDATE", UUID.class, alertId).isEmpty();
    }

    private boolean isConfirmed(UUID alertId) {
        return "CONFIRMED".equals(db.queryForObject("SELECT voice_state FROM camera_ai_alerts WHERE id=?", String.class, alertId));
    }

    private boolean mockEnabled() {
        return mock.name().equals(mode) && mock.configured();
    }

    private boolean twilioEnabled() { return twilio.name().equals(mode) && twilio.configured(); }

    private static Attempt attempt(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Attempt(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3));
    }

    private static String phone(String input) {
        String phone = input.replaceAll("[\\s().-]", "");
        if (phone.matches("0[0-9]{9}")) phone = "+84" + phone.substring(1);
        if (!phone.matches("\\+[1-9][0-9]{7,14}")) phone = "";
        return phone;
    }

    private static Instant instant(java.sql.ResultSet row, int index) throws java.sql.SQLException {
        Timestamp value = row.getTimestamp(index);
        return value == null ? null : value.toInstant();
    }
}

