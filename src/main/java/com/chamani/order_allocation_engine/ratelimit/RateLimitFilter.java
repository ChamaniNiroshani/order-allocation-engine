package com.chamani.order_allocation_engine.ratelimit;

import com.chamani.order_allocation_engine.exception.RateLimitedWarn;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;

/**
 * Per client IP rate limiting of {@code /api/**} (docs/adr/0012). Everything else (actuator, Swagger UI, static files)
 * is not limited.
 *
 * It FAILS OPEN: if Redis does not answer, the request goes through. Losing the limit for a while is better than losing
 * the whole API because of it.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    public static final String REMAINING_HEADER = "X-RateLimit-Remaining";
    static final URI PROBLEM_TYPE = URI.create("urn:problem-type:rate-limit-exceeded");

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    /** Decodes the path and drops ";..." parameters, as request mapping does: "/%61pi/x" must not dodge the limit. */
    private static final UrlPathHelper PATHS = new UrlPathHelper();

    private final RedisRateLimiter limiter;
    private final RateLimitProperties properties;
    private final RateLimitMetrics metrics;
    private final ObjectMapper objectMapper;
    private final ClientIpResolver clientIps;
    /** At most one WARN a minute while Redis is unavailable, with a count of the ones skipped. */
    private final RateLimitedWarn unavailableWarn = new RateLimitedWarn(60_000);

    public RateLimitFilter(RedisRateLimiter limiter, RateLimitProperties properties, RateLimitMetrics metrics,
                           ObjectMapper objectMapper) {
        this.limiter = limiter;
        this.properties = properties;
        this.metrics = metrics;
        this.objectMapper = objectMapper;
        this.clientIps = new ClientIpResolver(properties.trustForwardedFor());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        RateLimitPolicy policy = policyFor(request.getMethod(), PATHS.getPathWithinApplication(request));
        if (policy == null) {
            chain.doFilter(request, response);
            return;
        }

        ConsumptionProbe probe;
        try {
            probe = limiter.tryConsume("rl:" + policy.id() + ":" + clientIps.resolve(request), properties.limit(policy));
        } catch (RateLimiterUnavailableException e) {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
            unavailableWarn.warn(log, "Rate limiter unavailable, letting requests through: {}: {}",
                    cause.getClass().getSimpleName(), cause.getMessage());
            metrics.count(policy, RateLimitMetrics.Outcome.BYPASSED);
            chain.doFilter(request, response);
            return;
        }

        response.setHeader(REMAINING_HEADER, String.valueOf(probe.getRemainingTokens()));
        if (probe.isConsumed()) {
            metrics.count(policy, RateLimitMetrics.Outcome.ALLOWED);
            chain.doFilter(request, response);
            return;
        }
        metrics.count(policy, RateLimitMetrics.Outcome.REJECTED);
        reject(response, policy, wholeSecondsUp(probe.getNanosToWaitForRefill()));
    }

    /** @return null when the path is not limited */
    static RateLimitPolicy policyFor(String method, String path) {
        if (HttpMethod.POST.matches(method) && path.equals("/api/demo/concurrency-runs")) {
            return RateLimitPolicy.DEMO_HEAVY;
        }
        if (isUnder(path, "/api/demo")) {
            return RateLimitPolicy.DEMO;
        }
        return isUnder(path, "/api") ? RateLimitPolicy.API : null;
    }

    private static boolean isUnder(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    static long wholeSecondsUp(long nanos) {
        return Math.max(1, Math.ceilDiv(nanos, NANOS_PER_SECOND));
    }

    /**
     * An RFC 9457 problem body that also carries the {@code timestamp}, {@code error} and {@code message} fields every
     * other error of this API has (GlobalExceptionHandler), so a client can read all errors the same way.
     */
    private void reject(HttpServletResponse response, RateLimitPolicy policy, long retryAfterSeconds) throws IOException {
        String detail = "Too many requests. Try again in " + retryAfterSeconds + " s.";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, detail);
        problem.setType(PROBLEM_TYPE);
        problem.setTitle(HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase());
        problem.setProperty("policy", policy.id());
        problem.setProperty("timestamp", Instant.now().toString());
        problem.setProperty("error", HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase());
        problem.setProperty("message", detail);

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
