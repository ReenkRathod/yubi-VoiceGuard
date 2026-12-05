package com.voiceguard.api.queue;

import java.util.List;
import java.util.Map;

public interface ExecutionQueueService {

  String queueMode();

  void enqueueJobs(List<ExecutionJobPayload> jobs, int maxRetries, int baseBackoffMs);

  Map<String, Object> getMetrics();

  record ExecutionJobPayload(
      String jobId,
      String runId,
      String ownerId,
      String agentId,
      String policyId,
      String scenarioRecordId) {}
}
