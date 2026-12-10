package com.app_theo_doi_suc_khoe.profile;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface MonitoringAddressRepository extends JpaRepository<MonitoringAddress, UUID> {
    Optional<MonitoringAddress> findByProfileId(UUID profileId);
}
