package com.khankiddo.learning.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 远程 Streamable HTTP MCP 与轻量 OAuth 2.1 PKCE 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.mcp")
public class McpProperties {

    private boolean enabled = true;

    private String publicBaseUrl = "https://khankiddo.top";

    private String oauthClientId = "khankiddo-chatgpt-plugin";

    private List<String> oauthAllowedRedirectUriPrefixes = List.of(
            "https://chatgpt.com/",
            "https://chat.openai.com/",
            "https://oauth-redirect.googleusercontent.com/r/",
            "https://oauth-redirect-sandbox.googleusercontent.com/r/",
            "https://claude.ai/api/mcp/auth_callback",
            "https://claude.com/api/mcp/auth_callback",
            "https://www.cursor.com/agents/mcp/oauth/callback",
            "https://www.doubao.com/",
            "https://doubao.com/",
            "https://www.coze.cn/",
            "https://www.coze.com/",
            "http://localhost:",
            "http://127.0.0.1:"
    );

    private long oauthCodeTtlSeconds = 300;

    private int maxDetailItems = 20;

    private int defaultRecentAnalysesLimit = 5;

    private int maxRecentAnalysesLimit = 20;

    public String normalizedPublicBaseUrl() {
        String base = StringUtils.hasText(publicBaseUrl) ? publicBaseUrl.trim() : "https://khankiddo.top";
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}
