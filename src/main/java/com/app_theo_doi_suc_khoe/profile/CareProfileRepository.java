package com.app_theo_doi_suc_khoe.profile;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import java.util.*;

public interface CareProfileRepository extends JpaRepository<CareProfile, UUID> {
    List<CareProfile> findByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<CareProfile> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CareProfile p where p.id = :id and p.ownerId = :ownerId")
    Optional<CareProfile> lockByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CareProfile p where p.id = :id")
    Optional<CareProfile> lockById(UUID id);

    @Query("select p from CareProfile p where p.ownerId = :userId or exists "
            + "(select c.id from ProfileCaregiver c where c.profileId = p.id and c.userId = :userId) order by p.createdAt desc")
    List<CareProfile> findAccessible(UUID userId);
}
