package com.chamani.order_allocation_engine.ratelimit;

import io.lettuce.core.RedisURI;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** Throwaway Redis for the rate limit tests, the same image as compose.yaml. */
final class RedisContainers {

    private RedisContainers() {
    }

    static GenericContainer<?> create() {
        return new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
    }

    static RedisURI uri(GenericContainer<?> redis) {
        return RedisURI.create(redis.getHost(), redis.getFirstMappedPort());
    }
}
