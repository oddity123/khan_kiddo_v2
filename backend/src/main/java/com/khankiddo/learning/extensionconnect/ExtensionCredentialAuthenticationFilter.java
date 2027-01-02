package com.khankiddo.learning.extensionconnect;

import com.khankiddo.learning.security.AuthenticatedUser;
import com.khankiddo.learning.security.SecurityUtils;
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

/**
 * 识别 {@code Authorization: Bearer kk_ext_...}，写入与网站 JWT 相同的 {@link AuthenticatedUser}。
 */
@Component
@RequiredArgsConstructor
public class ExtensionCredentialAuthenticationFilter extends OncePerRequestFilter {

    private final ExtensionConnectService extensionConnectService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            resolveExtensionBearer(request).ifPresent(user ->
                    SecurityContextHolder.getContext().setAuthentication(SecurityUtils.createAuthentication(user)));
        }
        filterChain.doFilter(request, response);
    }

    private Optional<AuthenticatedUser> resolveExtensionBearer(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(header) || !header.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = header.substring(7).trim();
        if (!ExtensionConnectTokenSupport.isExtensionToken(token)) {
            return Optional.empty();
        }
        return extensionConnectService.resolveExtensionToken(token);
    }
}
