package com.voiceguard.api.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces tenant authentication context on protected routes. Accepts {@code x-tenant-id} header or
 * {@code Authorization: Bearer <token>} in prototype mode.
 */
@Component
public class TenantAuthFilter extends OncePerRequestFilter {

  public static final String TENANT_ATTR = "voiceguard.tenantId";

  private final ObjectMapper objectMapper;

  public TenantAuthFilter(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI();
    return path == null
        || path.equals("/health")
        || path.startsWith("/actuator")
        || !path.startsWith("/api/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String headerTenant = trimToNull(request.getHeader("x-tenant-id"));
    String authHeader = trimToNull(request.getHeader("authorization"));
    String bearerToken = null;
    if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
      bearerToken = trimToNull(authHeader.substring(7));
    }

    String tenantId = headerTenant != null ? headerTenant : bearerToken;
    if (tenantId == null) {
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setContentType(MediaType.APPLICATION_JSON_VALUE);
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("error", "UNAUTHORIZED");
      body.put("message", "Missing tenant authentication credentials.");
      objectMapper.writeValue(response.getOutputStream(), body);
      return;
    }

    request.setAttribute(TENANT_ATTR, tenantId);
    filterChain.doFilter(request, response);
  }

  public static String requireTenantId(HttpServletRequest request) {
    Object value = request.getAttribute(TENANT_ATTR);
    if (value instanceof String s && !s.isBlank()) {
      return s;
    }
    throw new IllegalStateException("Missing tenant context");
  }

  private static String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
