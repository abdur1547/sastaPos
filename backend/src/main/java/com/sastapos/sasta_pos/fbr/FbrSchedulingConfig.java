package com.sastapos.sasta_pos.fbr;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on Spring scheduling so {@link FbrOutboxWorker#scheduledPoll()} runs. Without it the
 * outbox was never polled and synced sales were never sent to FBR.
 */
@Configuration
@EnableScheduling
public class FbrSchedulingConfig {
}
