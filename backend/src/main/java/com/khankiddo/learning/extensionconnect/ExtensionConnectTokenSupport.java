package com.khankiddo.learning.extensionconnect;

import com.khankiddo.learning.util.CryptoTokenSupport;
import org.springframework.util.StringUtils;

/**
 * 扩展 opaque 凭证与 PKCE S256 工具。凭证明文前缀 {@link #TOKEN_PREFIX}。
 * 通用加密/摘要/PKCE 逻辑委托给 {@link CryptoTokenSupport}。
 */
public final class ExtensionConnectTokenSupport {

    public static final String TOKEN_PREFIX = "kk_ext_";

    private ExtensionConnectTokenSupport() {
    }

    public static boolean isExtensionToken(String token) {
        return StringUtils.hasText(token) && token.startsWith(TOKEN_PREFIX);
    }

    public static String newOpaqueToken() {
        return TOKEN_PREFIX + CryptoTokenSupport.randomUrlSafeToken();
    }

    public static String sha256Hex(String value) {
        return CryptoTokenSupport.sha256Hex(value);
    }

    /** PKCE S256：BASE64URL(SHA256(verifier))，无填充。 */
    public static String pkceS256Challenge(String codeVerifier) {
        return CryptoTokenSupport.pkceS256Challenge(codeVerifier);
    }

    public static boolean matchesPkce(String codeVerifier, String storedChallenge) {
        return CryptoTokenSupport.matchesPkce(codeVerifier, storedChallenge);
    }

    public static String newCodeVerifier() {
        return CryptoTokenSupport.randomUrlSafeToken();
    }
}
