package com.app_theo_doi_suc_khoe.sharing;

import com.app_theo_doi_suc_khoe.auth.*;
import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.config.CareFeatures;
import com.app_theo_doi_suc_khoe.notification.CareNotificationService;
import com.app_theo_doi_suc_khoe.shift.CareShiftRepository;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CareTeamService {
    private final ProfileAccessService access;
    private final ProfileCaregiverRepository caregivers;
    private final UserAccountRepository users;
    private final CareShiftRepository shifts;
    private final CareNotificationService notifications;
    private final Clock clock;
    private final CareFeatures features;
    private final org.springframework.jdbc.core.JdbcTemplate cameraDb;

    public record AddCaregiverRequest(@NotBlank @Email @Size(max = 254) String email) { }
    public record CaregiverResponse(UUID userId, String fullName, String email, String role) {
        static CaregiverResponse from(UserAccount user, String role) {
            return new CaregiverResponse(user.getId(), user.getFullName(), user.getEmail(), role);
        }
    }

    public List<CaregiverResponse> list(UUID userId, UUID profileId) {
        var profile = access.requireAccessible(userId, profileId);
        List<CaregiverResponse> result = new ArrayList<>();
        result.add(CaregiverResponse.from(users.findById(profile.getOwnerId()).orElseThrow(ApiException::notFound), "OWNER"));
        List<UUID> memberIds = caregivers.findByProfileIdOrderByCreatedAtAsc(profileId).stream().map(ProfileCaregiver::getUserId).toList();
        users.findAllById(memberIds).forEach(u -> result.add(CaregiverResponse.from(u, "CAREGIVER")));
        return result;
    }

    @Transactional
    public CaregiverResponse add(UUID ownerId, UUID profileId, AddCaregiverRequest body) {
        var profile = access.lockOwned(ownerId, profileId);
        UserAccount member = users.findByEmail(body.email().strip().toLowerCase(Locale.ROOT)).orElseThrow(ApiException::notFound);
        if (profile.getOwnerId().equals(member.getId())) throw ApiException.badRequest("Tài khoản này đã là chủ hồ sơ.");
        if (caregivers.existsByProfileIdAndUserId(profileId, member.getId()))
            throw new ApiException(HttpStatus.CONFLICT, "Tài khoản đã được chia sẻ hồ sơ này.");
        ProfileCaregiver caregiver = new ProfileCaregiver();
        caregiver.setProfileId(profileId);
        caregiver.setUserId(member.getId());
        caregivers.saveAndFlush(caregiver);
        return CaregiverResponse.from(member, "CAREGIVER");
    }

    @Transactional
    public void remove(UUID ownerId, UUID profileId, UUID userId) {
        access.lockOwned(ownerId, profileId);
        ProfileCaregiver caregiver = caregivers.findByProfileIdAndUserId(profileId, userId).orElseThrow(ApiException::notFound);
        if (features.institutionalCareEnabled() && shifts.countOutstanding(profileId, userId, clock.instant()) > 0)
            throw new ApiException(HttpStatus.CONFLICT, "Hãy phân công lại ca chưa kết thúc và hoàn tất bàn giao trước khi thu hồi quyền.");
        caregivers.delete(caregiver);
        cameraDb.update("DELETE FROM camera_view_grants WHERE user_id=? AND camera_id IN (SELECT id FROM cameras WHERE profile_id=?)",userId,profileId);
        cameraDb.update("UPDATE camera_stream_sessions SET ended_at=? WHERE user_id=? AND ended_at IS NULL AND camera_id IN (SELECT id FROM cameras WHERE profile_id=?)",java.sql.Timestamp.from(clock.instant()),userId,profileId);
        notifications.removeRecipient(profileId, userId);
    }
}
