package com.chamani.order_allocation_engine.outbox;

import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/** Throwaway RabbitMQ for the outbox tests, the same image as compose.yaml. */
final class RabbitContainers {

    private RabbitContainers() {
    }

    static RabbitMQContainer create() {
        return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.3.9-management-alpine")
                .asCompatibleSubstituteFor("rabbitmq"));
    }
}
