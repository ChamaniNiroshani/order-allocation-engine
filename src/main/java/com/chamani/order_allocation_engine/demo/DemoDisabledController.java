package com.chamani.order_allocation_engine.demo;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * With demo off, every /api/demo path is a 404, for every method. Without this, Spring answers a POST to a path that
 * nothing maps with 405 (the static-resource handler only knows GET), which would reveal that the path is special.
 */
@Hidden
@RestController
@ConditionalOnProperty(prefix = "demo", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DemoDisabledController {

    private static final String DEMO_PATHS = "/api/demo/**";

    // Two mappings, not one without a method: the safe and the unsafe methods are each listed on purpose.
    @RequestMapping(path = DEMO_PATHS, method = {RequestMethod.GET, RequestMethod.HEAD, RequestMethod.OPTIONS})
    public void notFoundOnRead(HttpServletRequest request) throws NoResourceFoundException {
        throw notFound(request);
    }

    @RequestMapping(path = DEMO_PATHS,
            method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
    public void notFoundOnWrite(HttpServletRequest request) throws NoResourceFoundException {
        throw notFound(request);
    }

    private static NoResourceFoundException notFound(HttpServletRequest request) throws NoResourceFoundException {
        return new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI().substring(1));
    }
}
