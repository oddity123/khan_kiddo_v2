package com.khankiddo.learning.security;

import com.khankiddo.learning.exception.ForbiddenException;
import com.khankiddo.learning.exception.UnauthorizedException;
import com.khankiddo.learning.model.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.ObjectUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 当前登录用户访问入口。需「必须已登录」时用 {@link #requireUserId()} / {@link #requireCurrentUser()}，
 * 禁止在各 Service/Tool 内再复制一份 requireUserId。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static AuthenticatedUser getCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }

    public static Long getCurrentUserId() {
        AuthenticatedUser user = getCurrentUser();
        return user != null ? user.id() : null;
    }

    /**
     * 要求已登录，否则抛 {@link UnauthorizedException}。
     */
    public static Long requireUserId() {
        Long userId = getCurrentUserId();
        if (ObjectUtils.isEmpty(userId)) {
            throw new UnauthorizedException("未登录");
        }
        return userId;
    }

    /**
     * 要求已登录并返回用户主体，否则抛 {@link UnauthorizedException}。
     */
    public static AuthenticatedUser requireCurrentUser() {
        AuthenticatedUser user = getCurrentUser();
        if (ObjectUtils.isEmpty(user)) {
            throw new UnauthorizedException("未登录");
        }
        return user;
    }

    /**
     * 要求当前用户为管理员，否则抛 {@link ForbiddenException}。
     */
    public static void requireAdmin() {
        AuthenticatedUser user = requireCurrentUser();
        if (!UserRole.ADMIN.equals(user.role())) {
            throw new ForbiddenException("无管理员权限");
        }
    }

    public static boolean isAdmin() {
        AuthenticatedUser user = getCurrentUser();
        return ObjectUtils.isNotEmpty(user) && UserRole.ADMIN.equals(user.role());
    }

    /**
     * 构造统一的 {@link UsernamePasswordAuthenticationToken}（含 {@code ROLE_USER} 及可选 {@code ROLE_ADMIN}）。
     */
    public static UsernamePasswordAuthenticationToken createAuthentication(AuthenticatedUser user) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
        if (UserRole.ADMIN.equals(user.role())) {
            authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
        }
        return new UsernamePasswordAuthenticationToken(user, null, authorities);
    }

    /**
     * 构造包含指定用户认证信息的全新 {@link SecurityContext}（供异步线程绑定）。
     */
    public static SecurityContext createSecurityContext(AuthenticatedUser user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(createAuthentication(user));
        return context;
    }

    /**
     * 请求带了 Bearer 但未能解析为登录用户（过期/伪造）时拒绝，避免被当成游客。
     */
    public static void rejectStaleBearer(HttpServletRequest request) {
        if (ObjectUtils.isEmpty(request)) {
            return;
        }
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(header) || !header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return;
        }
        String token = header.substring(7).trim();
        if (!StringUtils.hasText(token)) {
            return;
        }
        if (ObjectUtils.isEmpty(getCurrentUserId())) {
            throw new UnauthorizedException("登录已失效，请重新登录");
        }
    }
}
