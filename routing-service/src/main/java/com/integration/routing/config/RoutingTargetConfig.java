package com.integration.routing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

/**
 * Dynamic routing table: which downstream REST endpoint a given mapping
 * profile's records should be delivered to. Backed by application.yml /
 * env vars for now — swap for a DB-backed RoutingRule table if you want
 * this editable at runtime via the dashboard.
 *
 * routing.targets.partnerA-claims-v1=http://downstream-api/claims
 */
@Configuration
@ConfigurationProperties(prefix = "routing")
public class RoutingTargetConfig {
    private Map<String, String> targets = new HashMap<>();

    public Map<String, String> getTargets() {
        return targets;
    }

    public void setTargets(Map<String, String> targets) {
        this.targets = targets;
    }

    public String resolve(String mappingProfile) {
        return targets.getOrDefault(mappingProfile, targets.get("default"));
    }
}
