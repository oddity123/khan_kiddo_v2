package com.khankiddo.learning.mcp.oauth;

import com.khankiddo.learning.config.AuthProperties;
import com.khankiddo.learning.config.McpProperties;
import com.khankiddo.learning.exception.BadRequestException;
import com.khankiddo.learning.exception.ForbiddenException;
import com.khankiddo.learning.exception.UnauthorizedException;
import com.khankiddo.learning.extensionconnect.ExtensionConnectTokenSupport;
import com.khankiddo.learning.mapper.UserMapper;
import com.khankiddo.learning.model.User;
import com.khankiddo.learning.model.UserRole;
import com.khankiddo.learning.security.JwtService;
import com.khankiddo.learning.util.TextSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class McpOAuthService {

    public static final String DEFAULT_SCOPE = "mcp:access";
    private static final long CSRF_TTL_SECONDS = 600;
    private static final int MAX_ENTRIES = 5000;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final McpProperties mcpProperties;
    private final AuthProperties authProperties;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;

    private final ConcurrentHashMap<String, Instant> csrfNonces = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AuthorizationCodeRecord> authCodes = new ConcurrentHashMap<>();

    public Map<String, Object> protectedResourceMetadata() {
        String base = mcpProperties.normalizedPublicBaseUrl();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("resource", base + "/api/mcp");
        meta.put("authorization_servers", List.of(base + "/api/mcp/oauth"));
        meta.put("scopes_supported", List.of(DEFAULT_SCOPE));
        meta.put("bearer_methods_supported", List.of("header"));
        return meta;
    }

    public Map<String, Object> authorizationServerMetadata() {
        String base = mcpProperties.normalizedPublicBaseUrl();
        String issuer = base + "/api/mcp/oauth";
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("issuer", issuer);
        meta.put("authorization_endpoint", issuer + "/authorize");
        meta.put("token_endpoint", issuer + "/token");
        meta.put("response_types_supported", List.of("code"));
        meta.put("grant_types_supported", List.of("authorization_code"));
        meta.put("code_challenge_methods_supported", List.of("S256"));
        meta.put("token_endpoint_auth_methods_supported", List.of("none"));
        meta.put("scopes_supported", List.of(DEFAULT_SCOPE));
        meta.put("authorization_response_iss_parameter_supported", true);
        return meta;
    }

    public AuthorizeRequest validateAuthorizeRequest(
            String responseType,
            String clientId,
            String redirectUri,
            String state,
            String codeChallenge,
            String codeChallengeMethod,
            String scope,
            String resource) {
        requireEnabled();
        if (!"code".equals(responseType)) {
            throw new BadRequestException("仅支持 response_type=code");
        }
        if (!StringUtils.hasText(clientId) || !mcpProperties.getOauthClientId().equals(clientId.trim())) {
            throw new BadRequestException("无效的 client_id");
        }
        String normalizedRedirect = validateRedirectUri(redirectUri);
        if (!StringUtils.hasText(codeChallenge)) {
            throw new BadRequestException("缺少 code_challenge");
        }
        if (!"S256".equals(codeChallengeMethod)) {
            throw new BadRequestException("仅支持 code_challenge_method=S256");
        }
        String normalizedScope = StringUtils.hasText(scope) ? scope.trim() : DEFAULT_SCOPE;
        String normalizedResource = TextSupport.trimToNull(resource);
        if (normalizedResource == null) {
            normalizedResource = mcpProperties.normalizedPublicBaseUrl() + "/api/mcp";
        }
        return new AuthorizeRequest(
                clientId.trim(),
                normalizedRedirect,
                TextSupport.trimToNull(state),
                codeChallenge.trim(),
                codeChallengeMethod,
                normalizedScope,
                normalizedResource
        );
    }

    public String issueCsrfNonce() {
        purgeExpired(csrfNonces, Instant.now(clock));
        if (csrfNonces.size() >= MAX_ENTRIES) {
            csrfNonces.clear();
        }
        String nonce = randomUrlSafeToken();
        csrfNonces.put(nonce, Instant.now(clock).plusSeconds(CSRF_TTL_SECONDS));
        return nonce;
    }

    public String authorizeWithPassword(
            AuthorizeRequest req,
            String csrfToken,
            String usernameRaw,
            String passwordRaw) {
        requireEnabled();
        Instant now = Instant.now(clock);
        purgeExpired(csrfNonces, now);
        Instant nonceExpiry = StringUtils.hasText(csrfToken) ? csrfNonces.remove(csrfToken.trim()) : null;
        if (nonceExpiry == null || !nonceExpiry.isAfter(now)) {
            throw new BadRequestException("授权表单已过期，请刷新页面后重试");
        }
        if (!StringUtils.hasText(usernameRaw) || !StringUtils.hasText(passwordRaw)) {
            throw new UnauthorizedException("请输入用户名和密码");
        }
        String username = usernameRaw.trim();
        User user = userMapper.findByUsername(username)
                .orElseThrow(() -> new UnauthorizedException("用户名或密码错误"));
        if (Boolean.FALSE.equals(user.getEnabled())) {
            throw new UnauthorizedException("账号已禁用");
        }
        if (!passwordEncoder.matches(passwordRaw, user.getPassword())) {
            throw new UnauthorizedException("用户名或密码错误");
        }

        purgeExpiredCodes(now);
        if (authCodes.size() >= MAX_ENTRIES) {
            authCodes.clear();
        }
        String code = randomUrlSafeToken();
        String role = StringUtils.hasText(user.getRole()) ? user.getRole() : UserRole.USER;
        authCodes.put(code, new AuthorizationCodeRecord(
                user.getId(),
                user.getUsername(),
                role,
                req.clientId(),
                req.redirectUri(),
                req.codeChallenge(),
                req.scope(),
                req.resource(),
                now.plusSeconds(Math.max(30, mcpProperties.getOauthCodeTtlSeconds()))
        ));

        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(req.redirectUri())
                .queryParam("code", code)
                .queryParam("iss", mcpProperties.normalizedPublicBaseUrl() + "/api/mcp/oauth");
        if (StringUtils.hasText(req.state())) {
            builder.queryParam("state", req.state());
        }
        return builder.build().encode().toUriString();
    }

    public Map<String, Object> exchangeCode(
            String grantType,
            String code,
            String clientId,
            String redirectUri,
            String codeVerifier,
            String resource) {
        if (!mcpProperties.isEnabled()) {
            throw new McpOAuthException("invalid_request", "MCP OAuth is disabled");
        }
        if (!"authorization_code".equals(grantType)) {
            throw new McpOAuthException("unsupported_grant_type", "Only authorization_code grant is supported");
        }
        if (!StringUtils.hasText(code) || !StringUtils.hasText(codeVerifier)) {
            throw new McpOAuthException("invalid_request", "Missing code or code_verifier");
        }
        if (!StringUtils.hasText(clientId) || !StringUtils.hasText(redirectUri)) {
            throw new McpOAuthException("invalid_request", "Missing client_id or redirect_uri");
        }

        Instant now = Instant.now(clock);
        purgeExpiredCodes(now);
        AuthorizationCodeRecord record = authCodes.remove(code.trim());
        if (record == null || !record.expiresAt().isAfter(now)) {
            throw new McpOAuthException("invalid_grant", "Authorization code is invalid or expired");
        }
        if (!record.clientId().equals(clientId.trim())) {
            throw new McpOAuthException("invalid_client", "client_id does not match authorization code");
        }
        if (!record.redirectUri().equals(redirectUri.trim())) {
            throw new McpOAuthException("invalid_grant", "redirect_uri does not match authorization request");
        }
        String reqResource = TextSupport.trimToNull(resource);
        if (reqResource != null && StringUtils.hasText(record.resource()) && !record.resource().equals(reqResource)) {
            throw new McpOAuthException("invalid_target", "resource does not match authorization request");
        }
        if (!ExtensionConnectTokenSupport.matchesPkce(codeVerifier, record.codeChallenge())) {
            throw new McpOAuthException("invalid_grant", "Invalid PKCE code_verifier");
        }

        String accessToken = jwtService.generateToken(record.userId(), record.username(), record.role());
        Map<String, Object> tokenResponse = new LinkedHashMap<>();
        tokenResponse.put("access_token", accessToken);
        tokenResponse.put("token_type", "Bearer");
        tokenResponse.put("expires_in", authProperties.getJwtExpirationHours() * 3600L);
        tokenResponse.put("scope", StringUtils.hasText(record.scope()) ? record.scope() : DEFAULT_SCOPE);
        return tokenResponse;
    }

    private String validateRedirectUri(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new BadRequestException("缺少 redirect_uri");
        }
        String trimmed = raw.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("redirect_uri 格式无效");
        }
        if (!StringUtils.hasText(uri.getScheme()) || uri.getRawFragment() != null) {
            throw new BadRequestException("redirect_uri 格式无效");
        }
        List<String> allowedPrefixes = mcpProperties.getOauthAllowedRedirectUriPrefixes();
        boolean allowed = !CollectionUtils.isEmpty(allowedPrefixes)
                && allowedPrefixes.stream()
                .filter(StringUtils::hasText)
                .anyMatch(prefix -> trimmed.startsWith(prefix.trim()));
        if (!allowed) {
            log.warn("Rejected MCP OAuth redirect_uri: scheme={}, host={}, path={}",
                    uri.getScheme(), uri.getHost(), uri.getPath());
            throw new BadRequestException("不支持的 redirect_uri");
        }
        return trimmed;
    }

    private void requireEnabled() {
        if (!mcpProperties.isEnabled()) {
            throw new ForbiddenException("MCP 服务暂未开放");
        }
    }

    private void purgeExpired(ConcurrentHashMap<String, Instant> map, Instant now) {
        map.entrySet().removeIf(e -> !e.getValue().isAfter(now));
    }

    private void purgeExpiredCodes(Instant now) {
        authCodes.entrySet().removeIf(e -> !e.getValue().expiresAt().isAfter(now));
    }

    private static String randomUrlSafeToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record AuthorizeRequest(
            String clientId,
            String redirectUri,
            String state,
            String codeChallenge,
            String codeChallengeMethod,
            String scope,
            String resource
    ) {
    }

    private record AuthorizationCodeRecord(
            Long userId,
            String username,
            String role,
            String clientId,
            String redirectUri,
            String codeChallenge,
            String scope,
            String resource,
            Instant expiresAt
    ) {
    }
}
