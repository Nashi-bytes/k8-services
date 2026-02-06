package com.example.hellomq.service;

import com.example.hellomq.model.Checkpoint;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class CheckpointStoreService {

    @Autowired(required = false)
    private RedisTemplate<String, String> redisTemplate;

    private final ObjectMapper objectMapper;

    @Value("${redis.enabled:false}")
    private boolean redisEnabled;

    private static final String CHECKPOINT_PREFIX = "checkpoint:";
    private static final long CHECKPOINT_TTL_DAYS = 30;

    // In-memory fallback storage
    private final Map<String, Checkpoint> inMemoryStore = new ConcurrentHashMap<>();

    public CheckpointStoreService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        log.info("CheckpointStoreService initialized. Redis enabled: {}", redisEnabled);
    }

    public void saveCheckpoint(Checkpoint checkpoint) {
        try {
            checkpoint.setLastCheckpointTime(LocalDateTime.now());
            String key = buildCheckpointKey(checkpoint.getWatcherId(), checkpoint.getResourceKind());

            if (redisEnabled && redisTemplate != null) {
                try {
                    String value = objectMapper.writeValueAsString(checkpoint);
                    redisTemplate.opsForValue().set(key, value, CHECKPOINT_TTL_DAYS, TimeUnit.DAYS);
                    log.debug("Saved checkpoint to Redis for watcher: {} kind: {}", checkpoint.getWatcherId(), checkpoint.getResourceKind());
                } catch (Exception e) {
                    log.warn("Failed to save checkpoint to Redis, using in-memory storage: {}", e.getMessage());
                    inMemoryStore.put(key, checkpoint);
                }
            } else {
                inMemoryStore.put(key, checkpoint);
                log.debug("Saved checkpoint to in-memory store for watcher: {} kind: {}", checkpoint.getWatcherId(), checkpoint.getResourceKind());
            }
        } catch (Exception e) {
            log.error("Failed to save checkpoint: {}", e.getMessage(), e);
        }
    }

    public Checkpoint getCheckpoint(String watcherId, String resourceKind) {
        try {
            String key = buildCheckpointKey(watcherId, resourceKind);

            if (redisEnabled && redisTemplate != null) {
                try {
                    String value = redisTemplate.opsForValue().get(key);
                    if (value != null) {
                        return objectMapper.readValue(value, Checkpoint.class);
                    }
                } catch (Exception e) {
                    log.warn("Failed to retrieve checkpoint from Redis, checking in-memory storage: {}", e.getMessage());
                    return inMemoryStore.get(key);
                }
            } else {
                return inMemoryStore.get(key);
            }
        } catch (Exception e) {
            log.error("Failed to retrieve checkpoint: {}", e.getMessage(), e);
        }
        return null;
    }

    public void updateResourceVersion(String watcherId, String resourceKind, String resourceVersion) {
        Checkpoint checkpoint = getCheckpoint(watcherId, resourceKind);
        if (checkpoint == null) {
            checkpoint = Checkpoint.builder()
                    .watcherId(watcherId)
                    .resourceKind(resourceKind)
                    .eventsProcessed(0L)
                    .build();
        }
        checkpoint.setLastProcessedResourceVersion(resourceVersion);
        checkpoint.setEventsProcessed(checkpoint.getEventsProcessed() + 1);
        saveCheckpoint(checkpoint);
    }

    private String buildCheckpointKey(String watcherId, String resourceKind) {
        return CHECKPOINT_PREFIX + watcherId + ":" + resourceKind;
    }
}
