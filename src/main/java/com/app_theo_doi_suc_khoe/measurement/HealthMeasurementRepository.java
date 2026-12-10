package com.app_theo_doi_suc_khoe.measurement;
import org.springframework.data.jpa.repository.*;import java.util.*;import java.time.Instant;
public interface HealthMeasurementRepository extends JpaRepository<HealthMeasurement,UUID>,JpaSpecificationExecutor<HealthMeasurement>{
 Optional<HealthMeasurement> findByIdAndProfileId(UUID id,UUID profileId);
 List<HealthMeasurement> findByProfileIdAndTypeAndMeasuredAtGreaterThanEqualAndMeasuredAtLessThanOrderByMeasuredAtAsc(UUID profileId,HealthMeasurement.Type type,Instant from,Instant to);
}
