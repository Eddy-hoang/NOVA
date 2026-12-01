package com.nova.integration.ai;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

/** Mints short-lived HS256 JWTs for Java -> Python /internal/v1/* calls. */
@Service
public class InternalServiceJwtService {

    private static final long INTERNAL_TOKEN_TTL_SECONDS = 120L;

    private final AiEngineProperties props;
    private final JwtEncoder jwtEncoder;

    public InternalServiceJwtService(AiEngineProperties props) {
        this.props = props;
        String rawSecret = props.getInternalJwtSecret();
        if (rawSecret == null || rawSecret.isBlank()) {
            this.jwtEncoder = null;
            return;
        }
        byte[] keyBytes = decodeSecret(rawSecret);
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "INTERNAL_SERVICE_JWT_SECRET must decode to at least 256 bits (32 bytes) for HS256.");
        }
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    public String issueBackendToken() {
        if (jwtEncoder == null) {
            throw new IllegalStateException("INTERNAL_SERVICE_JWT_SECRET is not configured.");
        }
        Instant now = Instant.now();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer(props.getIssuer())
                        .audience(List.of(props.getAudience()))
                        .subject("nova-backend")
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(INTERNAL_TOKEN_TTL_SECONDS))
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    static byte[] decodeSecret(String secret) {
        try {
            byte[] decoded = Base64.getDecoder().decode(secret);
            if (decoded.length >= 16) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
            // Fall back to raw UTF-8 bytes when non-base64 secret is provided.
        }
        return secret.getBytes(StandardCharsets.UTF_8);
    }
}
