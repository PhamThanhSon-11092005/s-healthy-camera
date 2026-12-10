package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.util.*;

@Service
@RequiredArgsConstructor
public class FamilyFaceService {
    private static final int DIMENSIONS = 128;
    private static final int SAMPLE_BYTES = DIMENSIONS * Float.BYTES;
    private static final double MATCH_DISTANCE = 0.54;
    private static final double MINIMUM_MARGIN = 0.06;

    private final JdbcTemplate db;
    private final CameraSecretCipher cipher;
    private final ProfileAccessService access;

    public record Enrollment(@NotNull @Size(min = 1, max = 3)
                             List<List<Float>> descriptors,
                             @NotNull @AssertTrue Boolean consent) {
        @Override public String toString() { return "Enrollment[redacted]"; }
    }

    public record Batch(@NotNull @Size(min = 1, max = 8)
                        List<List<Float>> descriptors) {
        @Override public String toString() { return "Batch[redacted]"; }
    }

    public record Match(UUID profileId, String fullName) {}
    public record Settings(@NotNull Boolean enabled) {}
    private record Template(Match identity, byte[] samples, boolean visible) {}
    private record Candidate(Template template, double distance) {}

    public List<UUID> enrolled(UUID owner) {
        return db.queryForList("""
                SELECT t.profile_id FROM family_face_templates t
                JOIN care_profiles p ON p.id=t.profile_id WHERE p.owner_id=?
                """, UUID.class, owner);
    }

    @Transactional
    public void enroll(UUID owner, UUID profile, Enrollment enrollment) {
        access.lockOwned(owner, profile);
        ByteBuffer bytes = ByteBuffer.allocate(SAMPLE_BYTES * enrollment.descriptors().size());
        enrollment.descriptors().forEach(descriptor -> {
            validate(descriptor);
            descriptor.forEach(bytes::putFloat);
        });
        String encrypted = cipher.encrypt(Base64.getEncoder().encodeToString(bytes.array()), context(profile));
        int updated = db.update("UPDATE family_face_templates SET descriptor_encrypted=?, enabled=TRUE WHERE profile_id=?", encrypted, profile);
        if (updated == 0) {
            db.update("INSERT INTO family_face_templates(profile_id,descriptor_encrypted) VALUES (?,?)", profile, encrypted);
        }
    }

    @Transactional
    public void remove(UUID owner, UUID profile) {
        access.lockOwned(owner, profile);
        db.update("DELETE FROM family_face_templates WHERE profile_id=?", profile);
    }

    public Settings settings(UUID owner, UUID profile) {
        if (!access.requireAccessible(owner, profile).getOwnerId().equals(owner)) throw ApiException.notFound();
        return new Settings(db.queryForList("SELECT enabled FROM family_face_templates WHERE profile_id=?",
                Boolean.class, profile).stream().findFirst().orElse(false));
    }

    @Transactional
    public Settings settings(UUID owner, UUID profile, Settings settings) {
        access.lockOwned(owner, profile);
        if (db.update("UPDATE family_face_templates SET enabled=? WHERE profile_id=?", settings.enabled(), profile) == 0) {
            throw ApiException.notFound();
        }
        return settings;
    }

    public List<Match> recognize(Camera camera, UUID viewer, Batch batch) {
        batch.descriptors().forEach(FamilyFaceService::validate);
        List<Template> templates = db.query("""
                SELECT p.id, p.full_name, t.descriptor_encrypted, (p.owner_id=? OR EXISTS (
                    SELECT 1 FROM profile_caregivers c WHERE c.profile_id=p.id AND c.user_id=?
                )) AS visible FROM family_face_templates t
                JOIN care_profiles p ON p.id=t.profile_id JOIN cameras c ON c.id=? AND c.owner_id=p.owner_id
                WHERE t.enabled=TRUE AND (c.profile_id IS NULL OR c.profile_id=p.id)
                """, (rs, row) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new Template(new Match(id, rs.getString("full_name")),
                    Base64.getDecoder().decode(cipher.decrypt(rs.getString("descriptor_encrypted"), context(id))),
                    rs.getBoolean("visible"));
        }, viewer, viewer, camera.getId());
        List<Candidate> candidates = batch.descriptors().stream().map(face -> match(templates, face)).toList();
        Map<UUID, Candidate> bestByPerson = new HashMap<>();
        for (Candidate candidate : candidates) {
            if (candidate != null && candidate.template().visible()) {
                bestByPerson.merge(candidate.template().identity().profileId(), candidate,
                        (left, right) -> left.distance() <= right.distance() ? left : right);
            }
        }
        return candidates.stream().map(candidate -> candidate != null &&
                        bestByPerson.get(candidate.template().identity().profileId()) == candidate
                ? candidate.template().identity() : new Match(null, null)).toList();
    }

    public Map<UUID, String> displayNames(Camera camera, UUID viewer, Set<UUID> detected) {
        if (detected.isEmpty()) return Map.of();
        Map<UUID, String> names = new HashMap<>();
        db.query("""
                SELECT p.id, p.full_name FROM family_face_templates t JOIN care_profiles p ON p.id=t.profile_id
                JOIN cameras c ON c.id=? AND c.owner_id=p.owner_id
                WHERE t.enabled=TRUE AND (c.profile_id IS NULL OR c.profile_id=p.id)
                AND (p.owner_id=? OR EXISTS (SELECT 1 FROM profile_caregivers g WHERE g.profile_id=p.id AND g.user_id=?))
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            UUID id = rs.getObject(1, UUID.class);
            if (detected.contains(id)) names.put(id, rs.getString(2));
        }, camera.getId(), viewer, viewer);
        return names;
    }

    private static Candidate match(List<Template> templates, List<Float> face) {
        Candidate best = null;
        double runnerUp = Double.POSITIVE_INFINITY;
        for (Template template : templates) {
            double distance = closestSample(template, face);
            if (best == null || distance < best.distance()) {
                if (best != null) runnerUp = best.distance();
                best = new Candidate(template, distance);
            } else {
                runnerUp = Math.min(runnerUp, distance);
            }
        }
        return best != null && best.distance() <= MATCH_DISTANCE && runnerUp - best.distance() >= MINIMUM_MARGIN
                ? best : null;
    }

    private static double closestSample(Template template, List<Float> face) {
        ByteBuffer samples = ByteBuffer.wrap(template.samples());
        double best = Double.POSITIVE_INFINITY;
        while (samples.hasRemaining()) {
            double distance = 0;
            for (float value : face) {
                double delta = value - samples.getFloat();
                distance += delta * delta;
            }
            best = Math.min(best, Math.sqrt(distance));
        }
        return best;
    }

    private static void validate(List<Float> descriptor) {
        if (descriptor == null || descriptor.size() != DIMENSIONS) {
            throw ApiException.badRequest("Invalid face descriptor.");
        }
        double norm = 0;
        for (Float item : descriptor) {
            if (item == null) throw ApiException.badRequest("Invalid face descriptor.");
            float value = item;
            if (!Float.isFinite(value) || Math.abs(value) > 2) {
                throw ApiException.badRequest("Mẫu nhận diện không hợp lệ.");
            }
            norm += (double) value * value;
        }
        if (norm < 0.25 || norm > 9) throw ApiException.badRequest("Mẫu nhận diện không hợp lệ.");
    }

    private static String context(UUID profile) {
        return profile + ":family-face-template-v1";
    }
}
