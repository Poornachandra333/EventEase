package com.eventease.client;

import com.eventease.dto.event.EventSummaryResponse;
import com.eventease.dto.ticket.TicketTypeResponse;
import com.eventease.exception.DownstreamServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

@Slf4j
@Component
public class EventCatalogClient {

    private final RestClient restClient;

    public EventCatalogClient(
            @Value("${app.event-service.url}") String eventServiceUrl,
            @Value("${app.event-service.connect-timeout:2s}") Duration connectTimeout,
            @Value("${app.event-service.read-timeout:3s}") Duration readTimeout) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        requestFactory.setReadTimeout(readTimeout);
        this.restClient = RestClient.builder()
                .baseUrl(eventServiceUrl + "/api/v1")
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    String correlationId = MDC.get("correlationId");
                    if (correlationId != null) {
                        request.getHeaders().set("X-Correlation-Id", correlationId);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }

    @Retry(name = "eventCatalog", fallbackMethod = "fallbackSearchEvents")
    @CircuitBreaker(name = "eventCatalog", fallbackMethod = "fallbackSearchEvents")
    public List<EventSummaryResponse> searchEvents(String title, String category, String city) {
        EventPageResponse response = restClient.get()
                .uri(uriBuilder -> {
                    var builder = uriBuilder.path("/events")
                            .queryParam("page", 0)
                            .queryParam("size", 10)
                            .queryParam("sort", "eventDate,asc");
                    if (StringUtils.hasText(title)) {
                        builder.queryParam("title", title);
                    }
                    if (StringUtils.hasText(category)) {
                        builder.queryParam("category", category);
                    }
                    if (StringUtils.hasText(city)) {
                        builder.queryParam("city", city);
                    }
                    return builder.build();
                })
                .retrieve()
                .body(EventPageResponse.class);
        return Objects.requireNonNull(response, "Event Service returned an empty search response").content();
    }

    @Retry(name = "eventCatalog", fallbackMethod = "fallbackTicketTypes")
    @CircuitBreaker(name = "eventCatalog", fallbackMethod = "fallbackTicketTypes")
    public List<TicketTypeResponse> getTicketTypesByEvent(Long eventId) {
        List<TicketTypeResponse> response = restClient.get()
                .uri("/events/{eventId}/ticket-types", eventId)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
        return Objects.requireNonNull(response, "Event Service returned an empty ticket-type response");
    }

    private List<EventSummaryResponse> fallbackSearchEvents(
            String title, String category, String city, Throwable exception) {
        log.warn("Event Service catalog search is unavailable");
        throw new DownstreamServiceUnavailableException("Event catalog");
    }

    private List<TicketTypeResponse> fallbackTicketTypes(Long eventId, Throwable exception) {
        log.warn("Event Service ticket lookup is unavailable");
        throw new DownstreamServiceUnavailableException("Event catalog");
    }

    private record EventPageResponse(List<EventSummaryResponse> content) {
    }
}
