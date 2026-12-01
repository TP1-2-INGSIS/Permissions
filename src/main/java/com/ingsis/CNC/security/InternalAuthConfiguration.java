package com.ingsis.CNC.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Service-to-service authentication: only Snippets calls this service and it sends the shared
 * {@code INTERNAL_API_TOKEN} in {@code X-Internal-Token}.
 *
 * <p>Enabled by default. A blank token stops the startup unless {@code INTERNAL_AUTH_ENABLED=false}
 * (tests and local development only).
 */
@Configuration(proxyBeanMethods = false)
public class InternalAuthConfiguration {

  static final String ENABLED_PROPERTY = "internal-auth.enabled";
  static final int RECOMMENDED_MIN_LENGTH = 32;

  private static final Logger LOG = LoggerFactory.getLogger(InternalAuthConfiguration.class);

  @Bean
  @Conditional(Enabled.class)
  public FilterRegistrationBean<InternalAuthFilter> internalAuthFilter(
      @Value("${internal-auth.token:}") String token) {
    String trimmed = token == null ? "" : token.strip();
    if (trimmed.isEmpty()) {
      throw new IllegalStateException(
          "INTERNAL_API_TOKEN must be set. Only for tests or local development, set "
              + "INTERNAL_AUTH_ENABLED=false to accept requests without it.");
    }
    if (trimmed.length() < RECOMMENDED_MIN_LENGTH) {
      LOG.warn(
          "INTERNAL_API_TOKEN is shorter than {} characters; use a long random value.",
          RECOMMENDED_MIN_LENGTH);
    }
    FilterRegistrationBean<InternalAuthFilter> registration =
        new FilterRegistrationBean<>(new InternalAuthFilter(trimmed));
    registration.setName("internalAuthFilter");
    registration.addUrlPatterns("/*");
    // After RequestIdFilter (HIGHEST_PRECEDENCE) so rejections carry the requestId.
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }

  @Bean
  @Conditional(Disabled.class)
  public SmartInitializingSingleton internalAuthDisabledWarning() {
    return () ->
        LOG.warn(
            "INTERNAL_AUTH_ENABLED=false: requests are accepted without X-Internal-Token. "
                + "Use it only for tests or local development.");
  }

  /**
   * Strict boolean: true/false (also on/off, yes/no, 1/0). Anything else stops the startup instead
   * of silently matching neither bean, which {@code @ConditionalOnBooleanProperty} would do.
   */
  static boolean isEnabled(Environment environment) {
    return Boolean.TRUE.equals(environment.getProperty(ENABLED_PROPERTY, Boolean.class, true));
  }

  static final class Enabled implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      return isEnabled(context.getEnvironment());
    }
  }

  static final class Disabled implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
      return !isEnabled(context.getEnvironment());
    }
  }
}
