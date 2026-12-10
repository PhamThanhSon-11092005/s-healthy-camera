package com.app_theo_doi_suc_khoe.profile;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "monitoring_addresses")
@Getter @Setter @NoArgsConstructor
public class MonitoringAddress extends BaseEntity {
    @Column(nullable = false, unique = true)
    private UUID profileId;
    @Column(nullable = false, length = 300)
    private String addressLine;
    @Column(nullable = false, length = 120)
    private String ward;
    @Column(nullable = false, length = 120)
    private String province;
    @Column(nullable = false, length = 2)
    private String countryCode;
    private Double latitude;
    private Double longitude;
}
