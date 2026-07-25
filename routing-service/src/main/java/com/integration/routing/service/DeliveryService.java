package com.integration.routing.service;

import com.integration.routing.config.RoutingTargetConfig;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;

/**
 * Delivers a canonical record to its downstream REST target.
 * Idempotency: before calling downstream, checks Redis for a key
 * "delivered:<recordId>". If present, the call is skipped (already
 * delivered) — protects against duplicate delivery on Kafka redelivery
 * after a crash/rebalance.
 * Retry: resilience4j retries transient failures (5xx, timeouts) with
 * exponential backoff, configured in application.yml.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryService {

    private final WebClient webClient = WebClient.builder().build();
    private final StringRedisTemplate redisTemplate;
    private final RoutingTargetConfig routingTargetConfig;

    private static final String DELIVERED_KEY_PREFIX = "delivered:";
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

    public boolean alreadyDelivered(String recordId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(DELIVERED_KEY_PREFIX + recordId));
    }

    @Retry(name = "downstreamDelivery")
    public void deliver(String recordId, String mappingProfile, String canonicalJson) {
        String targetUrl = routingTargetConfig.resolve(mappingProfile);
        if (targetUrl == null) {
            throw new IllegalStateException("No routing target configured for profile: " + mappingProfile);
        }

        log.info("Delivering record {} to {}", recordId, targetUrl);

        webClient.post()
                .uri(targetUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(canonicalJson)
                .retrieve()
                .toBodilessEntity()
                .block(Duration.ofSeconds(10));

        // mark delivered only after a successful downstream response
        redisTemplate.opsForValue().set(DELIVERED_KEY_PREFIX + recordId, "true", IDEMPOTENCY_TTL);
    }
}
