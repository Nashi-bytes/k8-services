package com.example.hellomq.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@RestController
public class HealthController {

    @GetMapping("/")
    public Map<String, Object> home() {
        Map<String, Object> response = new HashMap<>();
        response.put("application", "Hello RabbitMQ Sender");
        response.put("status", "running");
        response.put("timestamp", LocalDateTime.now());
        response.put("description", "Sends 'Hello World' messages to RabbitMQ every 30 seconds");
        return response;
    }
}

