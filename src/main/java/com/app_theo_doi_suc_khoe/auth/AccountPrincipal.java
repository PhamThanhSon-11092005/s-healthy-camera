package com.app_theo_doi_suc_khoe.auth;

import java.util.UUID;

public record AccountPrincipal(UUID userId, String tokenHash) { }
