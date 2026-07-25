package com.integration.routing.controller;

import com.integration.routing.config.RoutingTargetConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/routing")
@RequiredArgsConstructor
@CrossOrigin(origins = "*") // tighten in production; open for local dashboard dev
public class RoutingController {

    private final RoutingTargetConfig routingTargetConfig;

    @GetMapping("/targets")
    public Map<String, String> targets() {
        return routingTargetConfig.getTargets();
    }

    @GetMapping("/health")
    public String health() {
        return "routing-service is up";
    }
}
