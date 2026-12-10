package com.app_theo_doi_suc_khoe.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.app_theo_doi_suc_khoe.auth.AuthDtos.AuthResponse;
import com.app_theo_doi_suc_khoe.auth.AuthDtos.LoginRequest;
import com.app_theo_doi_suc_khoe.auth.AuthDtos.RegisterRequest;
import com.app_theo_doi_suc_khoe.auth.AuthDtos.UserResponse;
import com.app_theo_doi_suc_khoe.common.ApiException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserAccountRepository users;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    @Value("${app.auth.session-hours:12}")
    private long sessionHours;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        checkPasswordLength(request.password());
        String email = normalizeEmail(request.email());

        if (users.existsByEmail(email))
            throw new ApiException(HttpStatus.CONFLICT, "Email đã được đăng ký.");

        UserAccount user = new UserAccount();

        user.setEmail(email);
        user.setFullName(request.fullName().strip());
        user.setPasswordHash(encoder.encode(request.password()));
        
        return UserResponse.from(users.saveAndFlush(user));
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        checkPasswordLength(request.password());
        UserAccount user = users.findByEmail(normalizeEmail(request.email())).orElse(null);
        // Always perform a BCrypt comparison to reduce account enumeration through response timing.
        String hash = user == null ? DUMMY_HASH : user.getPasswordHash();
        boolean matches = encoder.matches(request.password(), hash);
        if (user == null || !matches) throw new ApiException(HttpStatus.UNAUTHORIZED, "Email hoặc mật khẩu không đúng.");
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthSession session = new AuthSession();
        session.setUserId(user.getId());
        session.setTokenHash(hashToken(token));
        session.setExpiresAt(clock.instant().plus(Duration.ofHours(sessionHours)));
        sessions.save(session);
        return new AuthResponse(token, "Bearer", session.getExpiresAt(), UserResponse.from(user));
    }

    @Transactional(readOnly = true)
    public Optional<AccountPrincipal> authenticate(String token) {
        if (!token.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();
        return sessions.findByTokenHashAndExpiresAtAfter(hashToken(token), clock.instant())
                .map(s -> new AccountPrincipal(s.getUserId(), s.getTokenHash()));
    }

    @Transactional(readOnly = true)
    public UserResponse me(AccountPrincipal principal) {
        return UserResponse.from(users.findById(principal.userId()).orElseThrow(ApiException::notFound));
    }

    @Transactional
    public void logout(AccountPrincipal principal) { sessions.deleteByTokenHash(principal.tokenHash()); }

    @Scheduled(fixedDelayString = "PT1H")
    @Transactional
    public void removeExpiredSessions() { sessions.deleteByExpiresAtBefore(clock.instant()); }

    public static String hashToken(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String normalizeEmail(String email) { return email.strip().toLowerCase(Locale.ROOT); }
    private static void checkPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw ApiException.badRequest("Mật khẩu không được vượt quá 72 byte UTF-8.");
    }

    private static final String DUMMY_HASH = "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW";
}
