package com.eventease.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * In-process fallback listener used when Kafka is disabled (app.kafka.enabled=false).
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "false")
public class InProcessBookingEventListener {

    @EventListener
    public void handleBookingCreated(BookingCreatedEvent event) {
        log.info("Handled booking-created event in-process for booking {}", event.getBookingReference());
    }

    @EventListener
    public void handleBookingCancelled(BookingCancelledEvent event) {
        log.info("Handled booking-cancelled event in-process for booking {}", event.getBookingReference());
    }

    @EventListener
    public void handlePaymentProcessed(PaymentProcessedEvent event) {
        log.info("Handled payment-processed event in-process for booking {}", event.getBookingReference());
    }
}
