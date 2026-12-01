package com.ingsis.CNC.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;

@ExtendWith(OutputCaptureExtension.class)
class InternalAuthConfigurationTest {

  private static final String TOKEN = "0123456789abcdef0123456789abcdef";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner().withUserConfiguration(InternalAuthConfiguration.class);

  @Test
  void enabledByDefaultAndRefusesToStartWithoutToken() {
    runner.run(ctx ->
        assertThat(ctx.getStartupFailure())
            .rootCause()
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("INTERNAL_API_TOKEN must be set"));
  }

  @Test
  void refusesToStartWithBlankToken() {
    runner
        .withPropertyValues("internal-auth.enabled=true", "internal-auth.token=   ")
        .run(ctx ->
            assertThat(ctx.getStartupFailure())
                .rootCause()
                .hasMessageContaining("INTERNAL_API_TOKEN must be set"));
  }

  @Test
  void registersTheFilterFirstForEveryPath(CapturedOutput output) {
    runner
        .withPropertyValues("internal-auth.token=" + TOKEN)
        .run(ctx -> {
          assertThat(ctx).hasNotFailed();
          FilterRegistrationBean<?> registration = ctx.getBean(FilterRegistrationBean.class);
          assertThat(registration.getFilter()).isInstanceOf(InternalAuthFilter.class);
          assertThat(registration.getUrlPatterns()).containsExactly("/*");
          assertThat(registration.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 10);
          assertThat(ctx.containsBean("internalAuthDisabledWarning")).isFalse();
        });
    assertThat(output).doesNotContain(TOKEN).doesNotContain("shorter than");
  }

  @Test
  void warnsAboutShortTokensWithoutLoggingThem(CapturedOutput output) {
    runner
        .withPropertyValues("internal-auth.token=short-token")
        .run(ctx -> assertThat(ctx).hasSingleBean(FilterRegistrationBean.class));
    assertThat(output)
        .contains("INTERNAL_API_TOKEN is shorter than 32 characters")
        .doesNotContain("short-token");
  }

  @ParameterizedTest
  @ValueSource(strings = {"false", "FALSE", "off", "no", "0"})
  void canBeDisabledForTestsAndWarnsOnce(String value, CapturedOutput output) {
    runner
        .withPropertyValues("internal-auth.enabled=" + value)
        .run(ctx -> {
          assertThat(ctx).hasNotFailed();
          assertThat(ctx).doesNotHaveBean(FilterRegistrationBean.class);
          assertThat(ctx).hasBean("internalAuthDisabledWarning");
        });
    String warning = "INTERNAL_AUTH_ENABLED=false: requests are accepted";
    assertThat(output.getOut().split(warning, -1)).hasSize(2);
  }

  @Test
  void unknownEnabledValueStopsTheStartupInsteadOfDisablingAuth() {
    runner
        .withPropertyValues("internal-auth.enabled=flase")
        .run(ctx -> assertThat(ctx).hasFailed());
  }
}
