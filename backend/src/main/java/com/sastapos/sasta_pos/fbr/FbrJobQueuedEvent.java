package com.sastapos.sasta_pos.fbr;

import java.util.UUID;

/** Published when a submission job is enqueued, so the worker can send it as soon as it commits. */
public record FbrJobQueuedEvent(UUID jobId) {
}
