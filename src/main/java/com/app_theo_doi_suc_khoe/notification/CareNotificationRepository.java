package com.app_theo_doi_suc_khoe.notification;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.*;
import java.util.*;

public interface CareNotificationRepository extends JpaRepository<CareNotification, UUID> {
    Page<CareNotification> findByRecipientId(UUID recipientId, Pageable pageable);
    Page<CareNotification> findByRecipientIdAndReadAtIsNull(UUID recipientId, Pageable pageable);
    Page<CareNotification> findByRecipientIdAndKindNotIn(UUID recipientId, Collection<CareNotification.Kind> kinds,
                                                       Pageable pageable);
    Page<CareNotification> findByRecipientIdAndKindNotInAndReadAtIsNull(UUID recipientId,
            Collection<CareNotification.Kind> kinds, Pageable pageable);
    Optional<CareNotification> findByIdAndRecipientId(UUID id, UUID recipientId);
    void deleteByProfileIdAndRecipientId(UUID profileId, UUID recipientId);
}
