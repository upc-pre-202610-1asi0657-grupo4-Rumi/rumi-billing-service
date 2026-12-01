package com.rumi.billing.infrastructure.messaging.rabbitmq;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.billing.application.BuildingDirectoryApplicationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Keeps the directory of buildings from BuildingRegistered. The body is read here, not by a message converter, so the
 * contract is only the JSON. A malformed or incomplete message goes to the dead letter queue; the same event delivered
 * twice is applied once.
 */
@Component
public class BuildingRegisteredSubscriber {

    private static final Logger LOGGER = LoggerFactory.getLogger(BuildingRegisteredSubscriber.class);

    private final BuildingDirectoryApplicationService directoryService;
    private final ObjectMapper objectMapper;

    public BuildingRegisteredSubscriber(BuildingDirectoryApplicationService directoryService,
                                        ObjectMapper objectMapper) {
        this.directoryService = directoryService;
        this.objectMapper = objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @RabbitListener(queues = BillingMessagingConfiguration.BUILDING_REGISTERED_QUEUE)
    public void onBuildingRegistered(Message message) {
        BuildingRegisteredMessage event = read(message);
        try {
            if (directoryService.applyBuildingRegistered(event.eventId(), event.buildingId(), event.name(),
                    event.administratorId(), event.occurredAt())) {
                LOGGER.info("Building {} added to the directory (event {})", event.buildingId(), event.eventId());
            } else {
                LOGGER.info("BuildingRegistered {} was already applied; discarded", event.eventId());
            }
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            LOGGER.info("BuildingRegistered {} was applied by a concurrent delivery; discarded", event.eventId());
        }
    }

    private BuildingRegisteredMessage read(Message message) {
        try {
            BuildingRegisteredMessage event = objectMapper.readValue(message.getBody(), BuildingRegisteredMessage.class);
            if (event == null || !event.isComplete()) {
                throw new AmqpRejectAndDontRequeueException("BuildingRegistered message is missing fields");
            }
            return event;
        } catch (IOException malformed) {
            throw new AmqpRejectAndDontRequeueException("BuildingRegistered message is not valid JSON", malformed);
        }
    }
}
