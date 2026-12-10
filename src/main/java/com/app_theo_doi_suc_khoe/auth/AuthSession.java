package com.app_theo_doi_suc_khoe.auth;

import com.app_theo_doi_suc_khoe.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_sessions")
@Getter @Setter @NoArgsConstructor
public class AuthSession extends BaseEntity {
    @Column(nullable = false)
    private UUID userId;
    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;
    @Column(nullable = false)
    private Instant expiresAt;
}
