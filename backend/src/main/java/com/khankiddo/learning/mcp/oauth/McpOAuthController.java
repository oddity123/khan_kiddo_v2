package com.khankiddo.learning.mcp.oauth;

import com.khankiddo.learning.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class McpOAuthController {

    private final McpOAuthService oauthService;
    private final McpOAuthPageRenderer pageRenderer;

    @GetMapping({
            "/api/mcp/.well-known/oauth-protected-resource",
            "/.well-known/oauth-protected-resource",
            "/.well-known/oauth-protected-resource/api/mcp"
    })
    public Map<String, Object> protectedResourceMetadata() {
        return oauthService.protectedResourceMetadata();
    }

    @GetMapping({
            "/api/mcp/oauth/.well-known/oauth-authorization-server",
            "/.well-known/oauth-authorization-server",
            "/.well-known/oauth-authorization-server/api/mcp/oauth"
    })
    public Map<String, Object> authorizationServerMetadata() {
        return oauthService.authorizationServerMetadata();
    }

    @GetMapping(value = "/api/mcp/oauth/authorize", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> authorizeForm(
            @RequestParam("response_type") String responseType,
            @RequestParam("client_id") String clientId,
            @RequestParam("redirect_uri") String redirectUri,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam("code_challenge") String codeChallenge,
            @RequestParam("code_challenge_method") String codeChallengeMethod,
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "resource", required = false) String resource) {
        var req = oauthService.validateAuthorizeRequest(
                responseType, clientId, redirectUri, state, codeChallenge, codeChallengeMethod, scope, resource);
        String html = pageRenderer.renderAuthorizePage(req, oauthService.issueCsrfNonce(), null, null);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                .body(html);
    }

    @PostMapping(value = "/api/mcp/oauth/authorize", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> authorizeSubmit(
            @RequestParam("csrf_token") String csrfToken,
            @RequestParam("response_type") String responseType,
            @RequestParam("client_id") String clientId,
            @RequestParam("redirect_uri") String redirectUri,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam("code_challenge") String codeChallenge,
            @RequestParam("code_challenge_method") String codeChallengeMethod,
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "resource", required = false) String resource,
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "password", required = false) String password) {
        var req = oauthService.validateAuthorizeRequest(
                responseType, clientId, redirectUri, state, codeChallenge, codeChallengeMethod, scope, resource);
        try {
            String location = oauthService.authorizeWithPassword(req, csrfToken, username, password);
            return ResponseEntity.status(HttpStatus.FOUND)
                    .cacheControl(CacheControl.noStore())
                    .location(URI.create(location))
                    .build();
        } catch (UnauthorizedException ex) {
            String html = pageRenderer.renderAuthorizePage(req, oauthService.issueCsrfNonce(), username, ex.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.parseMediaType("text/html;charset=UTF-8"))
                    .body(html);
        }
    }

    @PostMapping(
            value = "/api/mcp/oauth/token",
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> token(
            @RequestParam("grant_type") String grantType,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "client_id", required = false) String clientId,
            @RequestParam(value = "redirect_uri", required = false) String redirectUri,
            @RequestParam(value = "code_verifier", required = false) String codeVerifier,
            @RequestParam(value = "resource", required = false) String resource) {
        Map<String, Object> body = oauthService.exchangeCode(
                grantType, code, clientId, redirectUri, codeVerifier, resource);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(body);
    }

    @ExceptionHandler(McpOAuthException.class)
    public ResponseEntity<Map<String, String>> handleOAuthError(McpOAuthException ex) {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(Map.of(
                        "error", ex.getError(),
                        "error_description", ex.getMessage() != null ? ex.getMessage() : ex.getError()
                ));
    }
}
