package com.khankiddo.learning.util;

import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 通用安全随机令牌、SHA-256 摘要与 PKCE S256 工具。
 */
public final class CryptoTokenSupport {

    private static final int DEFAULT_TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private CryptoTokenSupport() {
    }

    public static String randomUrlSafeToken() {
        return randomUrlSafeToken(DEFAULT_TOKEN_BYTES);
    }

    public static String randomUrlSafeToken(int byteLength) {
        byte[] bytes = new byte[byteLength];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** PKCE S256：BASE64URL(SHA256(verifier))，无填充。 */
    public static String pkceS256Challenge(String codeVerifier) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean matchesPkce(String codeVerifier, String storedChallenge) {
        if (!StringUtils.hasText(codeVerifier) || !StringUtils.hasText(storedChallenge)) {
            return false;
        }
        return storedChallenge.equals(pkceS256Challenge(codeVerifier.trim()));
    }
}
