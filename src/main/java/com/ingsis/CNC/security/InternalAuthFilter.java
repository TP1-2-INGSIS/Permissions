package com.ingsis.CNC.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Accepts a request only when it carries {@value #HEADER} with the shared internal token. The
 * health endpoints stay open so the orchestrator can probe the service.
 */
public class InternalAuthFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Internal-Token";

  static final String UNAUTHORIZED_BODY =
      "{\"error\":\"UNAUTHORIZED\",\"message\":\"Missing or invalid internal token\","
          + "\"details\":[]}";

  private static final Logger LOG = LoggerFactory.getLogger(InternalAuthFilter.class);
  private static final String HEALTH_PATH = "/actuator/health";

  private final byte[] expectedToken;

  /**
   * @param expectedToken the shared token; it must not be blank (the configuration fails fast).
   */
  public InternalAuthFilter(String expectedToken) {
    if (expectedToken == null || expectedToken.isBlank()) {
      throw new IllegalArgumentException("The internal token must not be blank");
    }
    this.expectedToken = expectedToken.getBytes(StandardCharsets.UTF_8);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = pathWithinApplication(request);
    return path.equals(HEALTH_PATH) || path.startsWith(HEALTH_PATH + "/");
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String provided = request.getHeader(HEADER);
    if (provided != null && matches(provided)) {
      chain.doFilter(request, response);
      return;
    }
    // Never log the received value: it may be a real token sent to the wrong service.
    LOG.warn(
        "Rejected {} {}: {} header {}",
        request.getMethod(),
        sanitize(pathWithinApplication(request)),
        HEADER,
        provided == null ? "missing" : "invalid");
    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.getWriter().write(UNAUTHORIZED_BODY);
  }

  private boolean matches(String provided) {
    // Constant time over the expected token: the running time does not reveal a matching prefix.
    return MessageDigest.isEqual(expectedToken, provided.getBytes(StandardCharsets.UTF_8));
  }

  /** Decoded and normalized by the container (no "..", no ";params"), without the context path. */
  private static String pathWithinApplication(HttpServletRequest request) {
    String servletPath = request.getServletPath() == null ? "" : request.getServletPath();
    String pathInfo = request.getPathInfo() == null ? "" : request.getPathInfo();
    return servletPath + pathInfo;
  }

  private static String sanitize(String value) {
    return value.replaceAll("[\\r\\n\\t]", "_");
  }
}
