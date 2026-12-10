package com.app_theo_doi_suc_khoe.camera;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "cameras")
@Getter @Setter @NoArgsConstructor
public class Camera extends BaseEntity {
    public enum Status { NOT_CONNECTED, DISABLED }

    @Column(nullable = false)
    private UUID ownerId;
    private UUID profileId;
    @Column(nullable = false, length = 120)
    private String name;
    @Column(nullable = false, length = 4096)
    private String streamUrlEncrypted;
    @Column(length = 1024)
    private String usernameEncrypted;
    @Column(length = 2048)
    private String passwordEncrypted;
    @Column(nullable = false)
    private boolean enabled;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30)
    private Status status;
}
