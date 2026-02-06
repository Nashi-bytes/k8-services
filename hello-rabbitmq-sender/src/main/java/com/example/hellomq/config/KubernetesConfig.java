package com.example.hellomq.config;

import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@Slf4j
public class KubernetesConfig {

    @Bean
    public KubernetesClient kubernetesClient() {
        try {
            // Configure with reduced thread pool
            Config config = Config.autoConfigure(null);

            // Optimize for lower resource usage
            config.setConnectionTimeout(10000);
            config.setRequestTimeout(10000);
            config.setMaxConcurrentRequests(5); // Reduce concurrent requests
            config.setMaxConcurrentRequestsPerHost(2); // Reduce per-host requests

            KubernetesClient client = new KubernetesClientBuilder()
                    .withConfig(config)
                    .build();

            log.info("Kubernetes client configured successfully with optimized settings");
            return client;
        } catch (Exception e) {
            log.error("Failed to configure Kubernetes client: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to configure Kubernetes client", e);
        }
    }
}
