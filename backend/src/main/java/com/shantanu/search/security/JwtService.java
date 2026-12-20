package com.shantanu.search.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** Stateless HS256 JWT issuer and verifier using standard Java crypto. */
@Service
public class JwtService {

    public record Claims(long userId, String email, String role, long exp) {}

    private static final int MIN_SECRET_LENGTH = 32;
    private static final Base64.Encoder B64_ENC = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DEC = Base64.getUrlDecoder();

    private final byte[] secretBytes;
    private final long ttlSeconds;
    private final ObjectMapper mapper;

    public JwtService(
            @Value("${app.jwt.secret:}") String secret,
            @Value("${app.jwt.ttl-seconds:86400}") long ttlSeconds,
            ObjectMapper mapper) {
        if (secret == null || secret.isBlank() || secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "JWT_SECRET (app.jwt.secret) must be set and at least 32 characters long. "
                    + "Set JWT_SECRET in your environment or run with SPRING_PROFILES_ACTIVE=dev locally.");
        }
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.mapper = mapper;
    }

    public String issue(long userId, String email, String role) {
        try {
            long exp = Instant.now().getEpochSecond() + ttlSeconds;
            String header = b64(mapper.writeValueAsBytes(Map.of("alg", "HS256", "typ", "JWT")));
            String payload = b64(mapper.writeValueAsBytes(Map.of(
                    "sub", String.valueOf(userId),
                    "email", email,
                    "role", role,
                    "exp", exp)));
            String signingInput = header + "." + payload;
            String sig = sign(signingInput);
            return signingInput + "." + sig;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to issue JWT", e);
        }
    }

    public Optional<Claims> verify(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        String[] parts = token.split("\\.");
        if (parts.length != 3) return Optional.empty();

        try {
            String expectedSig = sign(parts[0] + "." + parts[1]);
            boolean validSig = MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8));
            if (!validSig) return Optional.empty();

            byte[] payloadBytes = B64_DEC.decode(parts[1]);
            @SuppressWarnings("unchecked")
            Map<String, Object> map = mapper.readValue(payloadBytes, Map.class);
            long exp = ((Number) map.get("exp")).longValue();
            if (Instant.now().getEpochSecond() >= exp) return Optional.empty();

            long userId = Long.parseLong(String.valueOf(map.get("sub")));
            String email = String.valueOf(map.get("email"));
            String role = String.valueOf(map.get("role"));
            return Optional.of(new Claims(userId, email, role, exp));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private String sign(String input) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
        return b64(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
    }

    private static String b64(byte[] bytes) {
        return B64_ENC.encodeToString(bytes);
    }
}
