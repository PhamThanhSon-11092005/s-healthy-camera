package com.app_theo_doi_suc_khoe.sos;

import com.app_theo_doi_suc_khoe.common.*;
import com.app_theo_doi_suc_khoe.notification.*;
import com.app_theo_doi_suc_khoe.sharing.ProfileAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;
import static com.app_theo_doi_suc_khoe.notification.CareNotification.Kind.*;
import static com.app_theo_doi_suc_khoe.sos.SosDtos.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SosService {
    private final SosRequestRepository requests;
    private final ProfileAccessService access;
    private final CareNotificationService notifications;
    private final Clock clock;

    @Transactional
    public SosResponse create(UUID userId, UUID profileId, SosRequestBody body, UUID submissionId) {
        var profile = access.lockAccessible(userId, profileId);
        String message = body.message().strip();
        if (submissionId != null) {
            var existing = requests.findByProfileIdAndRequestedByAndSubmissionId(profileId, userId, submissionId);
            if (existing.isPresent()) {
                var request = existing.get();
                if (!request.getMessage().equals(message)) {
                    throw new ApiException(org.springframework.http.HttpStatus.CONFLICT, "SOS submission already used.");
                }
                return SosResponse.from(request);
            }
        }
        SosRequest request = new SosRequest();
        request.setProfileId(profileId);
        request.setRequestedBy(userId);
        request.setMessage(message);
        request.setSubmissionId(submissionId);
        request.setStatus(SosRequest.Status.OPEN);
        requests.saveAndFlush(request);
        notifications.send(profileId, access.recipients(profile), SOS_REQUESTED, request.getId());
        return SosResponse.from(request);
    }

    public HistoryPage<SosResponse> list(UUID userId, UUID profileId, SosRequest.Status status, int page, int size) {
        access.requireAccessible(userId, profileId);
        var pageable = HistoryPage.request(page, size, "createdAt", "id");
        return HistoryPage.from(status == null ? requests.findByProfileId(profileId, pageable)
                : requests.findByProfileIdAndStatus(profileId, status, pageable), SosResponse::from);
    }

    public SosResponse get(UUID userId, UUID profileId, UUID requestId) {
        access.requireAccessible(userId, profileId);
        return SosResponse.from(requests.findByIdAndProfileId(requestId, profileId).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public SosResponse acknowledge(UUID userId, UUID profileId, UUID requestId) {
        var profile = access.lockAccessible(userId, profileId);
        SosRequest request = requests.lockByIdAndProfileId(requestId, profileId).orElseThrow(ApiException::notFound);
        if (request.getStatus() == SosRequest.Status.OPEN) {
            request.setStatus(SosRequest.Status.ACKNOWLEDGED);
            request.setAcknowledgedBy(userId);
            request.setAcknowledgedAt(clock.instant());
            requests.saveAndFlush(request);
            notifications.send(profileId, access.recipients(profile), SOS_ACKNOWLEDGED, requestId);
        }
        return SosResponse.from(request);
    }
}
