package com.eventease.event;

import com.eventease.config.KafkaConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

/**
 * Kafka consumer service that listens to booking and payment events.
 * Simulates notification dispatch (email/SMS) by logging event details.
 * In a production system, this would integrate with an email service (SendGrid, SES)
 * or SMS gateway (Twilio).
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true", matchIfMissing = true)
public class BookingEventConsumer {

    @KafkaListener(
            topics = KafkaConfig.TOPIC_BOOKING_CREATED,
            groupId = "eventease-notification-group",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void handleBookingCreated(BookingCreatedEvent event) {
        log.info("Consumed booking-created notification event");
    }

    @KafkaListener(
            topics = KafkaConfig.TOPIC_BOOKING_CANCELLED,
            groupId = "eventease-notification-group",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void handleBookingCancelled(BookingCancelledEvent event) {
        log.info("Consumed booking-cancelled notification event");
    }

    @KafkaListener(
            topics = KafkaConfig.TOPIC_PAYMENT_PROCESSED,
            groupId = "eventease-notification-group",
            containerFactory = "kafkaListenerContainerFactory"
    )
    public void handlePaymentProcessed(PaymentProcessedEvent event) {
        log.info("Consumed payment-processed notification event");
    }
}
