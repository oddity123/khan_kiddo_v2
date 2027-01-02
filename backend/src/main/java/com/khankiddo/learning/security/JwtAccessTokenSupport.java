package com.khankiddo.learning.security;

import com.khankiddo.learning.util.HttpQuerySupport;
import com.khankiddo.learning.util.TextSupport;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.http.server.ServerHttpRequest;

/**
 * 从查询参数解析 JWT（浏览器原生 WebSocket 不便带 Authorization 头）。
 * Filter 与 WebSocket HandshakeInterceptor 共用，禁止各处再复制一份。
 */
public final class JwtAccessTokenSupport {

    public static final String ACCESS_TOKEN_QUERY_PARAM = "access_token";

    private JwtAccessTokenSupport() {
    }

    /**
     * 从 Servlet 请求查询参数读取 {@link #ACCESS_TOKEN_QUERY_PARAM}；无则返回 {@code null}。
     */
    public static String resolveFromServletRequest(HttpServletRequest request) {
        if (ObjectUtils.isEmpty(request)) {
            return null;
        }
        return TextSupport.trimToNull(request.getParameter(ACCESS_TOKEN_QUERY_PARAM));
    }

    /**
     * 从 Spring {@link ServerHttpRequest} 解析 access_token（优先 Servlet 参数，否则从 rawQuery 解析）。
     */
    public static String resolveFromServerHttpRequest(ServerHttpRequest request) {
        return HttpQuerySupport.resolveParam(request, ACCESS_TOKEN_QUERY_PARAM);
    }

    /**
     * 从原始 query 字符串解析 {@code access_token}（URL 解码）；无则返回 {@code null}。
     */
    public static String resolveFromQueryString(String query) {
        return HttpQuerySupport.parseQueryParam(query, ACCESS_TOKEN_QUERY_PARAM);
    }
}
