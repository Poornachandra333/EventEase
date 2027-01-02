package com.eventease.event;

import com.eventease.config.KafkaConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/**
 * Event producer service responsible for publishing booking and payment domain events.
 * Uses Kafka when app.kafka.enabled=true, or falls back to Spring's in-process
 * ApplicationEventPublisher when Kafka is disabled.
 */
@Slf4j
@Service
public class BookingEventProducer {

    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final boolean kafkaEnabled;

    public BookingEventProducer(
            ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplateProvider,
            ApplicationEventPublisher applicationEventPublisher,
            @Value("${app.kafka.enabled:true}") boolean kafkaEnabled) {
        this.kafkaTemplateProvider = kafkaTemplateProvider;
        this.applicationEventPublisher = applicationEventPublisher;
        this.kafkaEnabled = kafkaEnabled;
    }

    /**
     * Publishes a BookingCreatedEvent to Kafka or the in-process event bus.
     */
    public void publishBookingCreated(BookingCreatedEvent event) {
        publish(KafkaConfig.TOPIC_BOOKING_CREATED, event.getBookingReference(), event, "booking-created");
    }

    /**
     * Publishes a BookingCancelledEvent to Kafka or the in-process event bus.
     */
    public void publishBookingCancelled(BookingCancelledEvent event) {
        publish(KafkaConfig.TOPIC_BOOKING_CANCELLED, event.getBookingReference(), event, "booking-cancelled");
    }

    /**
     * Publishes a PaymentProcessedEvent to Kafka or the in-process event bus.
     */
    public void publishPaymentProcessed(PaymentProcessedEvent event) {
        publish(KafkaConfig.TOPIC_PAYMENT_PROCESSED, event.getBookingReference(), event, "payment-processed");
    }

    private void publish(String topic, String key, Object event, String label) {
        if (!kafkaEnabled) {
            log.info("Publishing {} notification event in-process", label);
            applicationEventPublisher.publishEvent(event);
            return;
        }

        KafkaTemplate<String, Object> kafkaTemplate = kafkaTemplateProvider.getIfAvailable();
        if (kafkaTemplate == null) {
            log.warn("KafkaTemplate unavailable; publishing {} notification event in-process", label);
            applicationEventPublisher.publishEvent(event);
            return;
        }

        log.info("Publishing {} notification event", label);
        CompletableFuture<SendResult<String, Object>> future = kafkaTemplate.send(topic, key, event);
        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Failed to publish {} notification event", label);
            } else {
                log.info("Published {} notification event", label);
            }
        });
    }
}
