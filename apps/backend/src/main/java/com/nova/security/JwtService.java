package com.nova.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

/** Issues and verifies HS256 JWT access tokens and hashes opaque tokens via SHA-256. */
@Service
public class JwtService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final NovaSecurityProperties props;
    private final JwtEncoder jwtEncoder;
    private final JwtDecoder jwtDecoder;

    public JwtService(NovaSecurityProperties props) {
        this.props = props;
        byte[] keyBytes = Base64.getDecoder().decode(props.getSecretBase64());
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT secret must decode to at least 256 bits (32 bytes).");
        }
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        this.jwtDecoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    public JwtDecoder decoder() {
        return jwtDecoder;
    }

    public String issueAccessToken(UUID userId, UUID tenantId, String email, List<String> roles) {
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer(props.getIssuer())
                        .subject(userId.toString())
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(props.getAccessTtlSeconds()))
                        .claim("tenantId", tenantId.toString())
                        .claim("email", email)
                        .claim("roles", roles)
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public Jwt decode(String token) {
        return jwtDecoder.decode(token);
    }

    public long accessTtlSeconds() {
        return props.getAccessTtlSeconds();
    }

    public long refreshTtlSeconds() {
        return props.getRefreshTtlSeconds();
    }

    public static String generateOpaqueToken(int byteLength) {
        byte[] buf = new byte[byteLength];
        SECURE_RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    public static String sha256Hex(String rawToken) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
