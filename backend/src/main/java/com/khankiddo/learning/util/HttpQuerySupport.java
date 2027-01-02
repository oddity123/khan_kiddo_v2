package com.khankiddo.learning.util;

import org.apache.commons.lang3.ObjectUtils;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.util.StringUtils;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * HTTP / WebSocket 查询参数解析工具。
 */
public final class HttpQuerySupport {

    private HttpQuerySupport() {
    }

    /**
     * 从 Spring {@link ServerHttpRequest} 解析查询参数（优先 Servlet 参数，否则从 rawQuery 解析并 URL 解码）。
     */
    public static String resolveParam(ServerHttpRequest request, String name) {
        if (ObjectUtils.isEmpty(request) || !StringUtils.hasText(name)) {
            return null;
        }
        if (request instanceof ServletServerHttpRequest servletRequest) {
            String fromServlet = TextSupport.trimToNull(servletRequest.getServletRequest().getParameter(name));
            if (fromServlet != null) {
                return fromServlet;
            }
        }
        return parseQueryParam(request.getURI().getRawQuery(), name);
    }

    /**
     * 从原始 query 字符串解析指定参数（UTF-8 URL 解码并 trim）；缺失或为空返回 {@code null}。
     */
    public static String parseQueryParam(String rawQuery, String name) {
        if (!StringUtils.hasText(rawQuery) || !StringUtils.hasText(name)) {
            return null;
        }
        for (String part : rawQuery.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            if (name.equals(part.substring(0, eq))) {
                return TextSupport.trimToNull(URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
        return null;
    }
}
