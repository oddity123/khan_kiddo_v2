package com.khankiddo.learning.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        resolveBearerToken(request).ifPresent(user ->
                SecurityContextHolder.getContext().setAuthentication(SecurityUtils.createAuthentication(user)));
        filterChain.doFilter(request, response);
    }

    private Optional<AuthenticatedUser> resolveBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            // Non-JWT opaque tokens (e.g. kk_ext_*) return empty from parseToken and are handled by ExtensionCredentialAuthenticationFilter.
            if (StringUtils.hasText(token)) {
                return jwtService.parseToken(token);
            }
        }
        // 浏览器原生 WebSocket 不便带 Authorization 头；实时语音握手使用 access_token 查询参数
        String accessToken = JwtAccessTokenSupport.resolveFromServletRequest(request);
        if (StringUtils.hasText(accessToken)) {
            return jwtService.parseToken(accessToken);
        }
        return Optional.empty();
    }
}
