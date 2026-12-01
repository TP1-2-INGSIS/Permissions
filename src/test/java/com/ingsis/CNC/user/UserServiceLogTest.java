package com.ingsis.CNC.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class UserServiceLogTest {

  @Test
  void failureLogsWarnWithoutTheSearchText(CapturedOutput output) {
    UserService service =
        new UserService((search, limit) -> {
          throw new UsersProviderException("Auth0 timed out");
        });

    assertThatThrownBy(() -> service.searchUsers("someone@example.com", 5))
        .isInstanceOf(UsersProviderException.class);

    assertThat(output.getOut())
        .contains("WARN")
        .contains("users.search.failed queryLength=19 error=UsersProviderException")
        .doesNotContain("someone@example.com");
  }
}
