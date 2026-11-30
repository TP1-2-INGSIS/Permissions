package com.ingsis.CNC.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(OutputCaptureExtension.class)
class InternalAuthFilterTest {

  private static final String TOKEN = "0123456789abcdef0123456789abcdef";

  private final InternalAuthFilter filter = new InternalAuthFilter(TOKEN);

  /** Like Tomcat with the DispatcherServlet mapped to "/": the whole path is the servlet path. */
  private static MockHttpServletRequest request(String path) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
    request.setServletPath(path);
    return request;
  }

  private static MockFilterChain run(
      InternalAuthFilter filter, MockHttpServletRequest request, MockHttpServletResponse response)
      throws Exception {
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request, response, chain);
    return chain;
  }

  @Test
  void requestWithTheTokenPassesThrough() throws Exception {
    MockHttpServletRequest request = request("/permissions/check");
    request.addHeader(InternalAuthFilter.HEADER, TOKEN);
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request, response);

    assertThat(chain.getRequest()).isSameAs(request);
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @Test
  void requestWithoutTheHeaderIsRejectedWithTheErrorBody() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request("/permissions"), response);

    assertThat(chain.getRequest()).isNull();
    assertThat(response.getStatus()).isEqualTo(401);
    assertThat(response.getContentType()).startsWith("application/json");
    assertThat(response.getContentAsString())
        .isEqualTo(
            "{\"error\":\"UNAUTHORIZED\",\"message\":\"Missing or invalid internal token\","
                + "\"details\":[]}");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "wrong",
        "0123456789abcdef0123456789abcdeX",
        "0123456789abcdef",
        "0123456789abcdef0123456789abcdef0",
        " 0123456789abcdef0123456789abcdef"
      })
  void requestWithAnotherTokenIsRejected(String provided) throws Exception {
    MockHttpServletRequest request = request("/users");
    request.addHeader(InternalAuthFilter.HEADER, provided);
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request, response);

    assertThat(chain.getRequest()).isNull();
    assertThat(response.getStatus()).isEqualTo(401);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void healthEndpointsDoNotNeedTheToken(String path) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request(path), response);

    assertThat(chain.getRequest()).isNotNull();
    assertThat(response.getStatus()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/actuator",
        "/actuator/info",
        "/actuator/healthz",
        "/actuator/env",
        "/permissions/actuator/health",
        "/"
      })
  void everythingElseNeedsTheToken(String path) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request(path), response);

    assertThat(chain.getRequest()).isNull();
    assertThat(response.getStatus()).isEqualTo(401);
  }

  @Test
  void healthExemptionUsesThePathInfoWhenThereIsNoServletPath() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
    request.setPathInfo("/actuator/health");
    MockHttpServletResponse response = new MockHttpServletResponse();

    MockFilterChain chain = run(filter, request, response);

    assertThat(chain.getRequest()).isNotNull();
  }

  @Test
  void rejectionIsLoggedWithoutTheReceivedValue(CapturedOutput output) throws Exception {
    MockHttpServletRequest request = request("/permissions");
    request.addHeader(InternalAuthFilter.HEADER, "leaked-secret-value");

    run(filter, request, new MockHttpServletResponse());

    assertThat(output).contains("Rejected GET /permissions: X-Internal-Token header invalid");
    assertThat(output).doesNotContain("leaked-secret-value").doesNotContain(TOKEN);
  }

  @Test
  void missingHeaderIsLoggedAsMissing(CapturedOutput output) throws Exception {
    run(filter, request("/users"), new MockHttpServletResponse());

    assertThat(output).contains("Rejected GET /users: X-Internal-Token header missing");
  }

  @Test
  void blankExpectedTokenIsRefused() {
    assertThatThrownBy(() -> new InternalAuthFilter("  "))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new InternalAuthFilter(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
