package com.chamani.order_allocation_engine.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.lettuce.core.RedisURI;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.util.StringUtils;

/** Wires the limiter when {@code rate-limit.enabled} is true (the default). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RedisProperties.class)
public class RateLimitConfiguration {

    /** After RequestIdFilter (so a 429 has its X-Request-Id) and the HTTP observation filter (so a 429 is measured). */
    static final int FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean(destroyMethod = "close")
    RedisRateLimiter redisRateLimiter(RedisProperties redis, RateLimitProperties properties) {
        return new RedisRateLimiter(redisUri(redis), properties.redisTimeout());
    }

    @Bean
    ApplicationRunner rateLimiterWarmUp(RedisRateLimiter limiter) {
        return args -> limiter.warmUp();
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilter(RedisRateLimiter limiter, RateLimitProperties properties,
                                                            MeterRegistry registry, ObjectMapper objectMapper) {
        var registration = new FilterRegistrationBean<>(
                new RateLimitFilter(limiter, properties, new RateLimitMetrics(registry), objectMapper));
        registration.setOrder(FILTER_ORDER);
        return registration;
    }

    static RedisURI redisUri(RedisProperties redis) {
        RedisURI.Builder uri = RedisURI.builder()
                .withHost(redis.getHost())
                .withPort(redis.getPort())
                .withDatabase(redis.getDatabase())
                .withSsl(redis.getSsl().isEnabled());
        if (StringUtils.hasText(redis.getPassword())) {
            if (StringUtils.hasText(redis.getUsername())) {
                uri.withAuthentication(redis.getUsername(), redis.getPassword().toCharArray());
            } else {
                uri.withPassword(redis.getPassword().toCharArray());
            }
        }
        return uri.build();
    }
}
