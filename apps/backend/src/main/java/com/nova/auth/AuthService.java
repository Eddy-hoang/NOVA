package com.nova.auth;

import com.nova.audit.AuditService;
import com.nova.common.ApiException;
import com.nova.security.JwtService;
import com.nova.user.Tenant;
import com.nova.user.TenantRepository;
import com.nova.user.User;
import com.nova.user.UserRepository;
import com.nova.user.UserRole;
import com.nova.user.UserRoleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Handles registration, login, refresh token rotation/reuse detection, and logout. */
@Service
public class AuthService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditService auditService) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public AuthTokensResponse register(String email, String password, String displayName) {
        String normalizedEmail = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "AUTH_EMAIL_EXISTS",
                    "Email Already Registered",
                    "conflict",
                    "An account with this email already exists.");
        }

        Instant now = Instant.now();
        UUID tenantId = UUID.randomUUID();
        tenantRepository.save(new Tenant(tenantId, displayName.trim() + " Workspace", now));

        UUID userId = UUID.randomUUID();
        String hash = passwordEncoder.encode(password);
        User user = userRepository.save(new User(userId, tenantId, normalizedEmail, displayName.trim(), hash, now));
        userRoleRepository.save(new UserRole(userId, "ROLE_USER"));

        auditService.record(tenantId, userId, "USER", "AUTH_REGISTER", "USER", userId, "SUCCESS", Map.of());
        return issueTokenPair(user, List.of("ROLE_USER"), now);
    }

    @Transactional
    public AuthTokensResponse login(String email, String password) {
        String normalizedEmail = email.trim().toLowerCase();
        User user =
                userRepository
                        .findByEmailIgnoreCase(normalizedEmail)
                        .orElseThrow(() -> invalidCredentials());

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            auditService.recordIsolated(
                    user.getTenantId(),
                    user.getId(),
                    "USER",
                    "AUTH_LOGIN",
                    "USER",
                    user.getId(),
                    "DENIED",
                    Map.of("reason", "bad_password"));
            throw invalidCredentials();
        }

        List<String> roles = userRoleRepository.findRoleNamesByUserId(user.getId());
        Instant now = Instant.now();
        auditService.record(user.getTenantId(), user.getId(), "USER", "AUTH_LOGIN", "USER", user.getId(), "SUCCESS", Map.of());
        return issueTokenPair(user, roles, now);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthTokensResponse refresh(String rawRefreshToken) {
        String hash = JwtService.sha256Hex(rawRefreshToken);
        RefreshToken existing =
                refreshTokenRepository
                        .findByTokenHash(hash)
                        .orElseThrow(() -> invalidToken("Invalid refresh token."));

        Instant now = Instant.now();
        if (existing.getRevokedAt() != null || existing.getReplacedBy() != null) {
            // Token reuse detected -> revoke entire family for user
            refreshTokenRepository.revokeAllActiveForUser(existing.getUserId(), now);
            User owner = userRepository.findById(existing.getUserId()).orElse(null);
            if (owner != null) {
                auditService.recordIsolated(
                        owner.getTenantId(),
                        owner.getId(),
                        "USER",
                        "AUTH_REFRESH_REUSE",
                        "REFRESH_TOKEN",
                        existing.getId(),
                        "DENIED",
                        Map.of());
            }
            throw invalidToken("Refresh token reuse detected. All sessions revoked.");
        }

        if (existing.getExpiresAt().isBefore(now)) {
            existing.revoke(now, null);
            throw invalidToken("Refresh token expired.");
        }

        User user =
                userRepository
                        .findById(existing.getUserId())
                        .orElseThrow(() -> invalidToken("User not found."));
        List<String> roles = userRoleRepository.findRoleNamesByUserId(user.getId());

        UUID newTokenId = UUID.randomUUID();
        existing.revoke(now, newTokenId);
        refreshTokenRepository.save(existing);

        return issueTokenPairWithId(user, roles, now, newTokenId);
    }

    @Transactional
    public void logout(UUID currentUserId, UUID currentTenantId, String rawRefreshToken) {
        String hash = JwtService.sha256Hex(rawRefreshToken);
        refreshTokenRepository
                .findByTokenHash(hash)
                .filter(rt -> rt.getUserId().equals(currentUserId))
                .ifPresent(
                        rt -> {
                            rt.revoke(Instant.now(), null);
                            refreshTokenRepository.save(rt);
                        });
        auditService.record(currentTenantId, currentUserId, "USER", "AUTH_LOGOUT", "USER", currentUserId, "SUCCESS", Map.of());
    }

    private AuthTokensResponse issueTokenPair(User user, List<String> roles, Instant now) {
        return issueTokenPairWithId(user, roles, now, UUID.randomUUID());
    }

    private AuthTokensResponse issueTokenPairWithId(
            User user, List<String> roles, Instant now, UUID refreshId) {
        String accessToken =
                jwtService.issueAccessToken(user.getId(), user.getTenantId(), user.getEmail(), roles);
        String rawRefresh = JwtService.generateOpaqueToken(48);
        String refreshHash = JwtService.sha256Hex(rawRefresh);
        refreshTokenRepository.save(
                new RefreshToken(
                        refreshId,
                        user.getId(),
                        refreshHash,
                        now.plusSeconds(jwtService.refreshTtlSeconds()),
                        now));
        return new AuthTokensResponse(
                accessToken, rawRefresh, "Bearer", jwtService.accessTtlSeconds());
    }

    private static ApiException invalidCredentials() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "AUTH_INVALID_CREDENTIALS",
                "Invalid Credentials",
                "unauthorized",
                "Email or password is incorrect.");
    }

    private static ApiException invalidToken(String detail) {
        return new ApiException(
                HttpStatus.UNAUTHORIZED,
                "AUTH_INVALID_REFRESH_TOKEN",
                "Invalid Refresh Token",
                "unauthorized",
                detail);
    }

    public record AuthTokensResponse(
            String accessToken, String refreshToken, String tokenType, long expiresInSeconds) {}
}
