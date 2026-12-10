package com.app_theo_doi_suc_khoe.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {
    Optional<UserAccount> findByEmail(String email);
    boolean existsByEmail(String email);
}
