package com.app_theo_doi_suc_khoe.camera;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import java.util.*;

public interface CameraRepository extends JpaRepository<Camera, UUID> {
    List<Camera> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    List<Camera> findByOwnerIdAndProfileIdOrderByCreatedAtDesc(UUID ownerId, UUID profileId);
    Optional<Camera> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Camera c where c.id = :id")
    Optional<Camera> lockById(UUID id);
}
