package com.khankiddo.learning.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.khankiddo.learning.extensionconnect.ExtensionConnectTokenSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class McpOAuthControllerTest {

    private static final String CLIENT_ID = "khankiddo-chatgpt-plugin";
    private static final String REDIRECT_URI = "https://chatgpt.com/connector_platform_oauth_redirect";
    private static final Pattern CSRF_PATTERN = Pattern.compile("name=\"csrf_token\" value=\"([^\"]+)\"");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM users");
    }

    @Test
    void metadataEndpointsReturnValidRfcDocuments() throws Exception {
        mockMvc.perform(get("/api/mcp/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value("https://khankiddo.top/api/mcp"))
                .andExpect(jsonPath("$.authorization_servers[0]").value("https://khankiddo.top/api/mcp/oauth"))
                .andExpect(jsonPath("$.scopes_supported[0]").value("mcp:access"));

        mockMvc.perform(get("/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value("https://khankiddo.top/api/mcp"));

        mockMvc.perform(get("/api/mcp/oauth/.well-known/oauth-authorization-server"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("https://khankiddo.top/api/mcp/oauth"))
                .andExpect(jsonPath("$.authorization_endpoint").value("https://khankiddo.top/api/mcp/oauth/authorize"))
                .andExpect(jsonPath("$.token_endpoint").value("https://khankiddo.top/api/mcp/oauth/token"))
                .andExpect(jsonPath("$.code_challenge_methods_supported[0]").value("S256"))
                .andExpect(jsonPath("$.token_endpoint_auth_methods_supported[0]").value("none"))
                .andExpect(jsonPath("$.authorization_response_iss_parameter_supported").value(true));

        mockMvc.perform(get("/.well-known/oauth-authorization-server"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("https://khankiddo.top/api/mcp/oauth"));
    }

    @Test
    void fullPkceOAuthRoundTripAndAccessMcp() throws Exception {
        registerUser("oauth_user", "secret12");
        String verifier = ExtensionConnectTokenSupport.newCodeVerifier();
        String challenge = ExtensionConnectTokenSupport.pkceS256Challenge(verifier);

        String csrf = fetchCsrfToken(challenge, "xyz-state");

        // Wrong password returns 401 and re-renders form with fresh CSRF
        MvcResult badPw = mockMvc.perform(post("/api/mcp/oauth/authorize")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("csrf_token", csrf)
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("state", "xyz-state")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256")
                        .param("scope", "mcp:access")
                        .param("username", "oauth_user")
                        .param("password", "wrongpass"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        String freshCsrf = extractCsrf(badPw.getResponse().getContentAsString());

        // Valid login redirects with authorization code, state, and iss
        MvcResult authRes = mockMvc.perform(post("/api/mcp/oauth/authorize")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("csrf_token", freshCsrf)
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("state", "xyz-state")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256")
                        .param("scope", "mcp:access")
                        .param("username", "oauth_user")
                        .param("password", "secret12"))
                .andExpect(status().isFound())
                .andReturn();

        String location = authRes.getResponse().getHeader("Location");
        assertThat(location).startsWith(REDIRECT_URI);
        var queryParams = UriComponentsBuilder.fromUri(URI.create(location)).build().getQueryParams();
        String code = queryParams.getFirst("code");
        assertThat(code).isNotBlank();
        assertThat(queryParams.getFirst("state")).isEqualTo("xyz-state");
        assertThat(queryParams.getFirst("iss")).isEqualTo("https://khankiddo.top/api/mcp/oauth");

        // Exchange code for JWT access_token
        MvcResult tokenRes = mockMvc.perform(post("/api/mcp/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("code_verifier", verifier))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.scope").value("mcp:access"))
                .andReturn();
        JsonNode tokenJson = objectMapper.readTree(tokenRes.getResponse().getContentAsString());
        String accessToken = tokenJson.path("access_token").asText();
        assertThat(accessToken).isNotBlank();

        // Use token against /api/mcp
        mockMvc.perform(post("/api/mcp")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tools.length()").value(4));

        // Code replay must fail
        mockMvc.perform(post("/api/mcp/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("code_verifier", verifier))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void rejectsInvalidRedirectUriAndWrongPkceVerifier() throws Exception {
        registerUser("pkce_user", "secret12");
        String verifier = ExtensionConnectTokenSupport.newCodeVerifier();
        String challenge = ExtensionConnectTokenSupport.pkceS256Challenge(verifier);

        mockMvc.perform(get("/api/mcp/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", "https://evil.example.com/callback")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/mcp/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", "https://oauth-redirect.googleusercontent.com.evil.example/r/abc")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256"))
                .andExpect(status().isBadRequest());

        String csrf = fetchCsrfToken(challenge, "s1");
        MvcResult authRes = mockMvc.perform(post("/api/mcp/oauth/authorize")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("csrf_token", csrf)
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("state", "s1")
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256")
                        .param("username", "pkce_user")
                        .param("password", "secret12"))
                .andExpect(status().isFound())
                .andReturn();
        String code = UriComponentsBuilder.fromUri(URI.create(authRes.getResponse().getHeader("Location")))
                .build().getQueryParams().getFirst("code");

        mockMvc.perform(post("/api/mcp/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("code_verifier", "completely-wrong-verifier-value"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void allowsConfiguredAiClientRedirectUris() throws Exception {
        String verifier = ExtensionConnectTokenSupport.newCodeVerifier();
        String challenge = ExtensionConnectTokenSupport.pkceS256Challenge(verifier);
        String[] allowedUris = {
                "https://oauth-redirect.googleusercontent.com/r/user_bound_custom-mcp-f7519ce01848949bcabb2a6c",
                "https://oauth-redirect-sandbox.googleusercontent.com/r/custom-mcp-sandbox",
                "https://claude.ai/api/mcp/auth_callback",
                "https://claude.com/api/mcp/auth_callback",
                "https://www.cursor.com/agents/mcp/oauth/callback",
                "https://www.doubao.com/mcp/oauth/callback",
                "https://doubao.com/mcp/oauth/callback",
                "https://www.coze.cn/api/mcp/oauth/callback",
                "http://127.0.0.1:47834/oauth/callback"
        };
        for (String uri : allowedUris) {
            mockMvc.perform(get("/api/mcp/oauth/authorize")
                            .param("response_type", "code")
                            .param("client_id", CLIENT_ID)
                            .param("redirect_uri", uri)
                            .param("state", "s-multi")
                            .param("code_challenge", challenge)
                            .param("code_challenge_method", "S256")
                            .param("scope", "mcp:access"))
                    .andExpect(status().isOk());
        }
    }

    private String fetchCsrfToken(String challenge, String state) throws Exception {
        MvcResult formRes = mockMvc.perform(get("/api/mcp/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", CLIENT_ID)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("state", state)
                        .param("code_challenge", challenge)
                        .param("code_challenge_method", "S256")
                        .param("scope", "mcp:access"))
                .andExpect(status().isOk())
                .andReturn();
        return extractCsrf(formRes.getResponse().getContentAsString());
    }

    private static String extractCsrf(String html) {
        Matcher matcher = CSRF_PATTERN.matcher(html);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private void registerUser(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username
                                + "\",\"password\":\"" + password + "\",\"email\":\"" + username + "@example.com\"}"))
                .andExpect(status().isOk());
    }
}
