package com.app_theo_doi_suc_khoe.notification;

import com.app_theo_doi_suc_khoe.common.*;
import com.app_theo_doi_suc_khoe.config.CareFeatures;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.app_theo_doi_suc_khoe.notification.CareNotification.Kind;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CareNotificationService {
    private final CareNotificationRepository notifications;
    private final Clock clock;
    private final CareFeatures features;
    private final BrowserPush push;
    private static final Set<Kind> INSTITUTIONAL_KINDS = Set.of(
            Kind.SHIFT_ASSIGNED, Kind.HANDOVER_SUBMITTED, Kind.HANDOVER_ACCEPTED);

    public record NotificationResponse(UUID id, UUID profileId, Kind kind, UUID resourceId, Instant createdAt, Instant readAt) {
        static NotificationResponse from(CareNotification n) {
            return new NotificationResponse(n.getId(), n.getProfileId(), n.getKind(), n.getResourceId(), n.getCreatedAt(), n.getReadAt());
        }
    }

    @Transactional
    public void send(UUID profileId, Collection<UUID> recipients, Kind kind, UUID resourceId) {
        for (UUID recipient : new LinkedHashSet<>(recipients)) {
            CareNotification notification = new CareNotification();
            notification.setProfileId(profileId);
            notification.setRecipientId(recipient);
            notification.setKind(kind);
            notification.setResourceId(resourceId);
            if (push.handles(kind)) push.enqueue(notifications.saveAndFlush(notification));
            else notifications.save(notification);
        }
    }

    public HistoryPage<NotificationResponse> list(UUID userId, boolean unreadOnly, int page, int size) {
        var pageable = HistoryPage.request(page, size, "createdAt", "id");
        if (!features.institutionalCareEnabled()) {
            return HistoryPage.from(unreadOnly
                    ? notifications.findByRecipientIdAndKindNotInAndReadAtIsNull(userId, INSTITUTIONAL_KINDS, pageable)
                    : notifications.findByRecipientIdAndKindNotIn(userId, INSTITUTIONAL_KINDS, pageable),
                    NotificationResponse::from);
        }
        return HistoryPage.from(unreadOnly ? notifications.findByRecipientIdAndReadAtIsNull(userId, pageable)
                : notifications.findByRecipientId(userId, pageable), NotificationResponse::from);
    }

    @Transactional
    public NotificationResponse markRead(UUID userId, UUID notificationId) {
        CareNotification notification = notifications.findByIdAndRecipientId(notificationId, userId).orElseThrow(ApiException::notFound);
        if (notification.getReadAt() == null) notification.setReadAt(clock.instant());
        return NotificationResponse.from(notification);
    }

    @Transactional
    public void removeRecipient(UUID profileId, UUID userId) {
        notifications.deleteByProfileIdAndRecipientId(profileId, userId);
    }
}
