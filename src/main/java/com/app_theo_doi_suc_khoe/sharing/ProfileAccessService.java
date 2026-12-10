package com.app_theo_doi_suc_khoe.sharing;

import com.app_theo_doi_suc_khoe.common.ApiException;
import com.app_theo_doi_suc_khoe.profile.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfileAccessService {
    private final CareProfileRepository profiles;
    private final ProfileCaregiverRepository caregivers;

    public CareProfile requireAccessible(UUID userId, UUID profileId) {
        CareProfile profile = profiles.findById(profileId).orElseThrow(ApiException::notFound);
        if (!profile.getOwnerId().equals(userId) && !caregivers.existsByProfileIdAndUserId(profileId, userId))
            throw ApiException.notFound();
        return profile;
    }

    // Serializes team and schedule changes for the same profile within the caller's transaction.
    public CareProfile lockOwned(UUID ownerId, UUID profileId) {
        return profiles.lockByIdAndOwnerId(profileId, ownerId).orElseThrow(ApiException::notFound);
    }

    public CareProfile lockAccessible(UUID userId, UUID profileId) {
        CareProfile profile = profiles.lockById(profileId).orElseThrow(ApiException::notFound);
        if (!isCaregiver(profile, userId)) throw ApiException.notFound();
        return profile;
    }

    public boolean isCaregiver(CareProfile profile, UUID userId) {
        return profile.getOwnerId().equals(userId) || caregivers.existsByProfileIdAndUserId(profile.getId(), userId);
    }

    public Set<UUID> recipients(CareProfile profile) {
        Set<UUID> result = new LinkedHashSet<>();
        result.add(profile.getOwnerId());
        caregivers.findByProfileIdOrderByCreatedAtAsc(profile.getId()).forEach(c -> result.add(c.getUserId()));
        return result;
    }
}
