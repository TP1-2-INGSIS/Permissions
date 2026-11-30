package com.ingsis.CNC.security;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ingsis.CNC.user.UserController;
import com.ingsis.CNC.user.UserService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** The filter is applied to the real MVC stack (no database needed). */
@WebMvcTest(
    controllers = UserController.class,
    properties = "internal-auth.token=" + InternalAuthWebTest.TOKEN)
@Import(InternalAuthConfiguration.class)
class InternalAuthWebTest {

  static final String TOKEN = "web-test-token-0123456789abcdef0123";

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserService userService;

  @Test
  void requestWithoutTokenGets401AndNeverReachesTheController() throws Exception {
    mockMvc
        .perform(get("/users"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));

    verify(userService, never()).searchUsers(anyString(), anyInt());
  }

  @Test
  void requestWithWrongTokenGets401() throws Exception {
    mockMvc
        .perform(get("/users").header(InternalAuthFilter.HEADER, TOKEN + "x"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void requestWithTokenReachesTheController() throws Exception {
    when(userService.searchUsers("", 10)).thenReturn(List.of());

    mockMvc
        .perform(get("/users").header(InternalAuthFilter.HEADER, TOKEN))
        .andExpect(status().isOk());
  }
}
