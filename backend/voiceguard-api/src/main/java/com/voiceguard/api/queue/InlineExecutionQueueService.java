package com.voiceguard.api.queue;

import java.util.List;
import java.util.Map;

/** No-op queue used when QUEUE_MODE=inline (jobs execute synchronously in-process). */
public final class InlineExecutionQueueService implements ExecutionQueueService {

  @Override
  public String queueMode() {
    return "inline";
  }

  @Override
  public void enqueueJobs(List<ExecutionJobPayload> jobs, int maxRetries, int baseBackoffMs) {
    // Inline mode does not enqueue; ExecutionService runs jobs directly.
  }

  @Override
  public Map<String, Object> getMetrics() {
    return null;
  }
}
