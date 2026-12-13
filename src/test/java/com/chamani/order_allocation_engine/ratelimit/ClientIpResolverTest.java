package com.chamani.order_allocation_engine.ratelimit;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    private static final String LOAD_BALANCER = "10.0.0.5";

    private final ClientIpResolver trusting = new ClientIpResolver(true);
    private final ClientIpResolver notTrusting = new ClientIpResolver(false);

    private static MockHttpServletRequest request(String... forwardedForLines) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/warehouses");
        request.setRemoteAddr(LOAD_BALANCER);
        for (String line : forwardedForLines) {
            request.addHeader("X-Forwarded-For", line);
        }
        return request;
    }

    @Test
    void withoutTheHeader_usesTheRemoteAddress() {
        assertThat(trusting.resolve(request())).isEqualTo(LOAD_BALANCER);
    }

    @Test
    void singleEntry_isTheClient() {
        assertThat(trusting.resolve(request("203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    void severalEntries_useTheRightMost_soASpoofedLeftEntryChangesNothing() {
        assertThat(trusting.resolve(request("6.6.6.6, 198.51.100.1,203.0.113.7"))).isEqualTo("203.0.113.7");
        assertThat(trusting.resolve(request("7.7.7.7, 203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    void severalHeaderLines_useTheLastEntryOfTheLastOne() {
        assertThat(trusting.resolve(request("6.6.6.6", "7.7.7.7, 203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    void ipv6_isReducedToOneSpelling() {
        assertThat(trusting.resolve(request("2001:DB8::1"))).isEqualTo(trusting.resolve(request("2001:db8:0:0:0:0:0:1")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "unknown", "example.com", "999.1.1.1", "1.2.3", "203.0.113.7, garbage",
            "203.0.113.7,", "::::::", "abc:def", "203.0.113.7:4711", "1.2.3.4\nforged log line"})
    void aRightMostEntryThatIsNotAnAddress_fallsBackToTheRemoteAddress(String header) {
        assertThat(trusting.resolve(request(header))).isEqualTo(LOAD_BALANCER);
    }

    @Test
    void whenNotTrusted_theHeaderIsIgnored() {
        assertThat(notTrusting.resolve(request("203.0.113.7"))).isEqualTo(LOAD_BALANCER);
    }

    /** The prod profile runs ForwardedHeaderFilter, which would hand out the address the CLIENT wrote into the header. */
    @Test
    void behindSpringsForwardedHeaderFilter_theSpoofedEntryIsStillNotUsed() throws ServletException, IOException {
        AtomicReference<ServletRequest> wrapped = new AtomicReference<>();
        new ForwardedHeaderFilter().doFilter(request("6.6.6.6, 203.0.113.7"), new MockHttpServletResponse(),
                (req, res) -> wrapped.set(req));
        HttpServletRequest seenByLaterFilters = (HttpServletRequest) wrapped.get();

        assertThat(seenByLaterFilters.getRemoteAddr()).isEqualTo("6.6.6.6"); // why the resolver unwraps
        assertThat(trusting.resolve(seenByLaterFilters)).isEqualTo("203.0.113.7");
        assertThat(notTrusting.resolve(seenByLaterFilters)).isEqualTo(LOAD_BALANCER);
    }
}
