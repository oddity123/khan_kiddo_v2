package com.khankiddo.learning.config;

import com.khankiddo.learning.extensionconnect.ExtensionCredentialAuthenticationFilter;
import com.khankiddo.learning.security.JwtAuthenticationFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ExtensionCredentialAuthenticationFilter extensionCredentialAuthenticationFilter;
    private final McpProperties mcpProperties;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // SSE / 异步请求完成时的二次 dispatch 不再携带 JWT，须放行否则 complete() 后抛 Access Denied
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                        .requestMatchers("/api/auth/login").permitAll()
                        .requestMatchers("/api/auth/register").permitAll()
                        .requestMatchers("/api/auth/logout").permitAll()
                        .requestMatchers("/api/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/site").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/home").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/feedback").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/conversation/llm-models").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/conversation/guest-quota").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/conversation/analyze/stream").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/conversation/practice-prompt").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/funnel/events").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/extension/connect/config").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/extension/connect/sessions").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/extension/connect/sessions/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/extension/connect/exchange").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/conversation/analysis-tasks/config").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/mcp/.well-known/oauth-protected-resource").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/mcp/oauth/.well-known/oauth-authorization-server").permitAll()
                        .requestMatchers(HttpMethod.GET, "/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/.well-known/oauth-authorization-server", "/.well-known/oauth-authorization-server/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/mcp/oauth/authorize").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/mcp/oauth/authorize").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/mcp/oauth/token").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/auth/me").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            if ("/api/mcp".equals(request.getRequestURI())) {
                                String resourceMetaUrl = mcpProperties.normalizedPublicBaseUrl()
                                        + "/api/mcp/.well-known/oauth-protected-resource";
                                response.setHeader("WWW-Authenticate",
                                        "Bearer resource_metadata=\"" + resourceMetaUrl + "\"");
                            }
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE + ";charset=UTF-8");
                            response.getWriter().write("{\"message\":\"未登录\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE + ";charset=UTF-8");
                            response.getWriter().write("{\"message\":\"无管理员权限\"}");
                        }))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(extensionCredentialAuthenticationFilter, JwtAuthenticationFilter.class);
        return http.build();
    }
}
