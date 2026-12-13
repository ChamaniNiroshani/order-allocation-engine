package com.chamani.order_allocation_engine.ratelimit;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletRequestWrapper;
import jakarta.servlet.http.HttpServletRequest;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Enumeration;
import java.util.regex.Pattern;

/**
 * Which IP address a request is counted against.
 *
 * By default it is the address the connection came from. Behind a load balancer that address is the load balancer's, so
 * with {@code rate-limit.trust-forwarded-for=true} it is the RIGHT-MOST entry of {@code X-Forwarded-For}: the one the
 * load balancer appended. Everything left of it was sent by the client and can be anything. This is right for exactly
 * one proxy in front of the application, and only if the application cannot be reached around it.
 *
 * It reads the request as the server received it. Spring's ForwardedHeaderFilter
 * ({@code server.forward-headers-strategy=framework}, set in the prod profile) wraps the request so that
 * {@code getRemoteAddr()} returns the LEFT-most, client-chosen entry and the header is hidden.
 */
final class ClientIpResolver {

    static final String HEADER = "X-Forwarded-For";

    private static final String OCTET = "(25[0-5]|2[0-4]\\d|1?\\d?\\d)";
    private static final Pattern IPV4 = Pattern.compile("(" + OCTET + "\\.){3}" + OCTET);
    /** Only the characters of an IPv6 literal, so that parsing it can never turn into a DNS lookup. */
    private static final Pattern IPV6 = Pattern.compile("(?=.*:)[0-9a-fA-F:][0-9a-fA-F:.]{1,44}");

    private final boolean trustForwardedFor;

    ClientIpResolver(boolean trustForwardedFor) {
        this.trustForwardedFor = trustForwardedFor;
    }

    String resolve(HttpServletRequest request) {
        HttpServletRequest received = asReceived(request);
        if (trustForwardedFor) {
            String forwarded = rightMost(received.getHeaders(HEADER));
            if (forwarded != null) {
                return forwarded;
            }
        }
        return received.getRemoteAddr();
    }

    private static HttpServletRequest asReceived(HttpServletRequest request) {
        ServletRequest current = request;
        while (current instanceof ServletRequestWrapper wrapper) {
            current = wrapper.getRequest();
        }
        return (HttpServletRequest) current;
    }

    /** @return the last entry of the last header line if it is an IP address, otherwise null */
    private static String rightMost(Enumeration<String> headerLines) {
        String last = null;
        while (headerLines.hasMoreElements()) {
            last = headerLines.nextElement();
        }
        if (last == null) {
            return null;
        }
        return address(last.substring(last.lastIndexOf(',') + 1).trim());
    }

    /** @return the address in one canonical spelling (so it has one bucket), or null if the value is not an IP address */
    private static String address(String value) {
        if (IPV4.matcher(value).matches()) {
            return value;
        }
        if (!IPV6.matcher(value).matches()) {
            return null;
        }
        try {
            return InetAddress.getByName(value).getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }
}
