package com.ingsis.CNC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ingsis.CNC.security.InternalAuthFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Whole application with internal auth on: health stays open, everything else needs the token. */
@SpringBootTest(properties = "internal-auth.token=" + DemoApplicationTests.TOKEN)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoApplicationTests {

  static final String TOKEN = "integration-test-token-0123456789abcdef";

  @Autowired private MockMvc mockMvc;
  @Autowired private HealthEndpointGroups healthGroups;
  @Autowired private HealthContributorRegistry healthContributors;

  @Test
  void contextLoads() {}

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void healthIsUpWithoutTokenAndHidesComponents(String path) throws Exception {
    mockMvc
        .perform(get(path))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"))
        .andExpect(jsonPath("$.components").doesNotExist())
        .andExpect(jsonPath("$.details").doesNotExist());
  }

  @Test
  void readinessIncludesTheDatabaseAndLivenessDoesNot() {
    assertThat(healthContributors.getContributor("db")).isNotNull();
    assertThat(healthGroups.get("readiness").isMember("db")).isTrue();
    assertThat(healthGroups.get("readiness").isMember("readinessState")).isTrue();
    assertThat(healthGroups.get("liveness").isMember("livenessState")).isTrue();
    assertThat(healthGroups.get("liveness").isMember("db")).isFalse();
  }

  @Test
  void apiNeedsTheInternalToken() throws Exception {
    mockMvc
        .perform(get("/permissions").param("userId", "auth0|nobody"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    mockMvc
        .perform(
            get("/permissions")
                .param("userId", "auth0|nobody")
                .header(InternalAuthFilter.HEADER, TOKEN))
        .andExpect(status().isOk());
  }

  @Test
  void otherActuatorEndpointsAreNotExposed() throws Exception {
    mockMvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get("/actuator/env").header(InternalAuthFilter.HEADER, TOKEN))
        .andExpect(status().isNotFound());
  }
}
