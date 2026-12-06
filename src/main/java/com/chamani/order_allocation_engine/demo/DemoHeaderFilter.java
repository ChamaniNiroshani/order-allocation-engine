package com.chamani.order_allocation_engine.demo;

import com.chamani.order_allocation_engine.concurrency.LockingMode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Reads the demo headers and makes them visible to the engine for the length of the request. The bean exists only when
 * {@code demo.enabled=true}: otherwise there is no filter and the headers are ordinary unknown headers that nothing reads.
 *
 * A header with a value that is not allowed is a 400, not silently ignored: a console that sends "OPTMISTIC" should be told.
 */
@Component
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "true")
public class DemoHeaderFilter extends OncePerRequestFilter {

    public static final String LOCKING_MODE_HEADER = "X-Demo-Locking-Mode";
    public static final String PAYMENT_HEADER = "X-Demo-Payment";

    private final ObjectMapper objectMapper;

    public DemoHeaderFilter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LockingMode lockingMode;
        try {
            lockingMode = parse(request.getHeader(LOCKING_MODE_HEADER), LockingMode.class);
        } catch (IllegalArgumentException e) {
            reject(response, LOCKING_MODE_HEADER + " must be one of " + Arrays.toString(LockingMode.values()));
            return;
        }

        DemoPayment payment;
        try {
            payment = parse(request.getHeader(PAYMENT_HEADER), DemoPayment.class);
        } catch (IllegalArgumentException e) {
            reject(response, PAYMENT_HEADER + " must be one of " + Arrays.toString(DemoPayment.values()));
            return;
        }

        try (DemoContext.Scope mode = DemoContext.withLockingMode(lockingMode);
             DemoContext.Scope outcome = DemoContext.withPayment(payment)) {
            chain.doFilter(request, response);
        }
    }

    /** @return null when the header is absent or blank, otherwise the constant of that name in any case */
    static <E extends Enum<E>> E parse(String value, Class<E> type) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
    }

    private void reject(HttpServletResponse response, String message) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.BAD_REQUEST.value());
        body.put("error", HttpStatus.BAD_REQUEST.getReasonPhrase());
        body.put("message", message);
        response.setStatus(HttpStatus.BAD_REQUEST.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
