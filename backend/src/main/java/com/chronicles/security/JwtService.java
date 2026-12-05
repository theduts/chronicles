package com.chronicles.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

@Service
public class JwtService {

    public static final String DEV_DEFAULT_SECRET_KEY =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private final Environment environment;

    @Value("${security.jwt.secret-key}")
    private String secretKey;

    @Value("${security.jwt.expiration-ms:86400000}")
    private long jwtExpiration;

    public JwtService() {
        this(null);
    }

    @Autowired
    public JwtService(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    void validateSecret() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("security.jwt.secret-key (JWT_SECRET_KEY) must be Base64 of at least 32 bytes (256 bits) and cannot be null or empty");
        }
        if (isProdProfileActive() && DEV_DEFAULT_SECRET_KEY.equals(secretKey.trim())) {
            throw new IllegalStateException("security.jwt.secret-key (JWT_SECRET_KEY) cannot use the default development key when the 'prod' profile is active");
        }
        try {
            getSigningKey();
        } catch (Exception e) {
            throw new IllegalStateException("security.jwt.secret-key (JWT_SECRET_KEY) must be Base64 of at least 32 bytes (256 bits): " + e.getMessage(), e);
        }
    }

    private boolean isProdProfileActive() {
        return environment != null && environment.acceptsProfiles(Profiles.of("prod"));
    }

    public static final String CLAIM_USER_ID = "uid";
    public static final String CLAIM_TOKEN_VERSION = "ver";

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractUserId(String token) {
        return extractClaim(token, claims -> claims.get(CLAIM_USER_ID, String.class));
    }

    public Integer extractTokenVersion(String token) {
        return extractClaim(token, claims -> {
            Object raw = claims.get(CLAIM_TOKEN_VERSION);
            if (raw instanceof Number number) {
                return number.intValue();
            }
            return null;
        });
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    public String generateToken(UserDetails userDetails) {
        Map<String, Object> extraClaims = new HashMap<>();
        if (userDetails instanceof com.chronicles.domain.User domainUser) {
            if (domainUser.getId() != null) {
                extraClaims.put(CLAIM_USER_ID, domainUser.getId().toString());
            }
            int tokenVersion = domainUser.getTokenVersion() != null ? domainUser.getTokenVersion() : 0;
            extraClaims.put(CLAIM_TOKEN_VERSION, tokenVersion);
        }
        return generateToken(extraClaims, userDetails);
    }

    public String generateToken(Map<String, Object> extraClaims, UserDetails userDetails) {
        return buildToken(extraClaims, userDetails, jwtExpiration);
    }

    private String buildToken(
            Map<String, Object> extraClaims,
            UserDetails userDetails,
            long expiration
    ) {
        return Jwts.builder()
                .claims(extraClaims)
                .subject(userDetails.getUsername())
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSigningKey())
                .compact();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        final String username = extractUsername(token);
        if (!username.equals(userDetails.getUsername()) || isTokenExpired(token)) {
            return false;
        }
        if (userDetails instanceof com.chronicles.domain.User domainUser) {
            if (domainUser.getId() != null) {
                final String tokenUid = extractUserId(token);
                if (!domainUser.getId().toString().equals(tokenUid)) {
                    return false;
                }
            }
            final Integer tokenVer = extractTokenVersion(token);
            final int expectedVer = domainUser.getTokenVersion() != null ? domainUser.getTokenVersion() : 0;
            return tokenVer != null && tokenVer == expectedVer;
        }
        return true;
    }

    private boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    private Date extractExpiration(String token) {
        return extractClaim(token, Claims::getExpiration);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private SecretKey getSigningKey() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        return Keys.hmacShaKeyFor(keyBytes);
    }
}
