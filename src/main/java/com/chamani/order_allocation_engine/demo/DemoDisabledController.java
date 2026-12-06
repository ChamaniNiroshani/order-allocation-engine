package com.chamani.order_allocation_engine.demo;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @RequestMapping("/api/demo/**")
    public void notFound(HttpServletRequest request) throws NoResourceFoundException {
        throw new NoResourceFoundException(HttpMethod.valueOf(request.getMethod()), request.getRequestURI().substring(1));
    }
}
