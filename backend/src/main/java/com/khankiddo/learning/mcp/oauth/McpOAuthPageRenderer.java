package com.khankiddo.learning.mcp.oauth;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

@Component
public class McpOAuthPageRenderer {

    public String renderAuthorizePage(
            McpOAuthService.AuthorizeRequest request,
            String csrfToken,
            String username,
            String errorMessage) {
        String errorBlock = StringUtils.hasText(errorMessage)
                ? "<div class=\"error\" role=\"alert\">" + esc(errorMessage) + "</div>"
                : "";
        return """
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>授权连接 Khan Kiddo</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: #f4f6fb; margin: 0; display: flex; min-height: 100vh; align-items: center; justify-content: center; color: #1d2433; }
                    .card { background: #fff; border-radius: 16px; box-shadow: 0 12px 32px rgba(29,36,51,0.08); width: 100%%; max-width: 400px; padding: 32px; box-sizing: border-box; }
                    h1 { margin: 0 0 8px; font-size: 20px; }
                    .sub { margin: 0 0 20px; font-size: 13px; color: #5b6476; line-height: 1.5; }
                    .scope { background: #eef3ff; color: #2452b5; border-radius: 8px; padding: 10px 12px; font-size: 12px; margin-bottom: 20px; }
                    .error { background: #fdecec; color: #b42318; border-radius: 8px; padding: 10px 12px; font-size: 13px; margin-bottom: 16px; }
                    label { display: block; font-size: 13px; font-weight: 500; margin-bottom: 6px; }
                    input[type="text"], input[type="password"] { width: 100%%; box-sizing: border-box; padding: 10px 12px; border: 1px solid #d4dae6; border-radius: 8px; font-size: 14px; margin-bottom: 14px; }
                    button { width: 100%%; background: #2f6fed; color: #fff; border: none; border-radius: 8px; padding: 11px 16px; font-size: 14px; font-weight: 600; cursor: pointer; }
                    button:hover { background: #2459c7; }
                  </style>
                </head>
                <body>
                  <main class="card">
                    <h1>授权连接 Khan Kiddo</h1>
                    <p class="sub">登录你的 Khan Kiddo 账号，允许 <strong>%s</strong> 访问你的口语对话分析与报告。</p>
                    <div class="scope">请求权限：%s</div>
                    %s
                    <form method="post" action="/api/mcp/oauth/authorize">
                      <input type="hidden" name="csrf_token" value="%s" />
                      <input type="hidden" name="response_type" value="code" />
                      <input type="hidden" name="client_id" value="%s" />
                      <input type="hidden" name="redirect_uri" value="%s" />
                      <input type="hidden" name="state" value="%s" />
                      <input type="hidden" name="code_challenge" value="%s" />
                      <input type="hidden" name="code_challenge_method" value="%s" />
                      <input type="hidden" name="scope" value="%s" />
                      <input type="hidden" name="resource" value="%s" />
                      <label for="username">用户名</label>
                      <input id="username" name="username" type="text" value="%s" autocomplete="username" required />
                      <label for="password">密码</label>
                      <input id="password" name="password" type="password" autocomplete="current-password" required />
                      <button type="submit">登录并授权</button>
                    </form>
                  </main>
                </body>
                </html>
                """.formatted(
                esc(request.clientId()),
                esc(request.scope()),
                errorBlock,
                esc(csrfToken),
                esc(request.clientId()),
                esc(request.redirectUri()),
                esc(request.state() != null ? request.state() : ""),
                esc(request.codeChallenge()),
                esc(request.codeChallengeMethod()),
                esc(request.scope()),
                esc(request.resource() != null ? request.resource() : ""),
                esc(username != null ? username : "")
        );
    }

    private static String esc(String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }
}
