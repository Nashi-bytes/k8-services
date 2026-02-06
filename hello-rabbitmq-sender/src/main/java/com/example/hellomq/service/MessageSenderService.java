package com.example.hellomq.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * This service has been replaced by VeleroWatcherService and EventRelayService.
 * The application now watches Velero CRDs and relays events to RabbitMQ.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MessageSenderService {

    // This class is kept for backward compatibility but is no longer actively used.
    // Event sending is now handled by EventRelayService triggered by VeleroWatcherService.

}
