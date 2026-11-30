package com.ingsis.CNC;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ingsis.CNC.security.InternalAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Whole application with internal auth on: every request needs the token. */
@SpringBootTest(properties = "internal-auth.token=" + DemoApplicationTests.TOKEN)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class DemoApplicationTests {

  static final String TOKEN = "integration-test-token-0123456789abcdef";

  @Autowired private MockMvc mockMvc;

  @Test
  void contextLoads() {}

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
}
