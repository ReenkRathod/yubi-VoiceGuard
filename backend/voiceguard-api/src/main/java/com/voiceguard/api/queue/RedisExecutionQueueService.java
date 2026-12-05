package com.voiceguard.api.queue;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

/**
 * Redis list-based execution queue with dead-letter queue and live counters.
 */
public final class RedisExecutionQueueService implements ExecutionQueueService, AutoCloseable {

  public static final String DEFAULT_QUEUE_KEY = "voiceguard:execution";

  private static final Logger log = LoggerFactory.getLogger(RedisExecutionQueueService.class);

  private final JedisPool pool;
  private final ObjectMapper objectMapper;
  private final String queueKey;
  private final String dlqKey;
  private final AtomicLong activeCount = new AtomicLong(0);
  private final AtomicLong completedCount = new AtomicLong(0);
  private final AtomicLong failedCount = new AtomicLong(0);

  public record QueuedJobEnvelope(
      String jobId,
      String runId,
      String ownerId,
      String agentId,
      String policyId,
      String scenarioRecordId,
      int maxRetries,
      int baseBackoffMs) {}

  public RedisExecutionQueueService(String redisUrl) {
    this(redisUrl, DEFAULT_QUEUE_KEY);
  }

  public RedisExecutionQueueService(String redisUrl, String queueKey) {
    String effectiveUrl = redisUrl == null || redisUrl.isBlank() ? "redis://127.0.0.1:6380" : redisUrl;
    this.queueKey = queueKey == null || queueKey.isBlank() ? DEFAULT_QUEUE_KEY : queueKey;
    this.dlqKey = this.queueKey + ":dlq";
    this.objectMapper = new ObjectMapper();
    URI uri = URI.create(effectiveUrl);
    String host = uri.getHost() == null ? "127.0.0.1" : uri.getHost();
    int port = uri.getPort() <= 0 ? 6379 : uri.getPort();
    JedisPoolConfig cfg = new JedisPoolConfig();
    cfg.setMaxTotal(32);
    this.pool = new JedisPool(cfg, host, port);
    log.info("Redis execution queue connected to {}:{} key={}", host, port, this.queueKey);
  }

  public String queueKey() {
    return queueKey;
  }

  public String dlqKey() {
    return dlqKey;
  }

  @Override
  public String queueMode() {
    return "redis";
  }

  @Override
  public void enqueueJobs(List<ExecutionJobPayload> jobs, int maxRetries, int baseBackoffMs) {
    if (jobs == null || jobs.isEmpty()) {
      return;
    }
    try (Jedis jedis = pool.getResource()) {
      String[] encoded = new String[jobs.size()];
      for (int i = 0; i < jobs.size(); i++) {
        ExecutionJobPayload job = jobs.get(i);
        QueuedJobEnvelope envelope =
            new QueuedJobEnvelope(
                job.jobId(),
                job.runId(),
                job.ownerId(),
                job.agentId(),
                job.policyId(),
                job.scenarioRecordId(),
                maxRetries,
                baseBackoffMs);
        encoded[i] = objectMapper.writeValueAsString(envelope);
      }
      jedis.rpush(queueKey, encoded);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to enqueue jobs to Redis", e);
    }
  }

  public QueuedJobEnvelope popJob() {
    try (Jedis jedis = pool.getResource()) {
      String raw = jedis.lpop(queueKey);
      if (raw == null) {
        return null;
      }
      return objectMapper.readValue(raw, QueuedJobEnvelope.class);
    } catch (Exception e) {
      log.warn("Failed to pop job from Redis queue {}: {}", queueKey, e.getMessage());
      return null;
    }
  }

  public void moveToDeadLetter(
      QueuedJobEnvelope envelope, String reason, int attemptsMade) {
    try (Jedis jedis = pool.getResource()) {
      Map<String, Object> dlqPayload = new HashMap<>();
      dlqPayload.put("jobId", envelope.jobId());
      dlqPayload.put("runId", envelope.runId());
      dlqPayload.put("ownerId", envelope.ownerId());
      dlqPayload.put("agentId", envelope.agentId());
      dlqPayload.put("policyId", envelope.policyId());
      dlqPayload.put("scenarioRecordId", envelope.scenarioRecordId());
      dlqPayload.put("reason", reason);
      dlqPayload.put("attemptsMade", attemptsMade);
      jedis.rpush(dlqKey, objectMapper.writeValueAsString(dlqPayload));
    } catch (Exception e) {
      log.error("Failed to push job {} to DLQ {}: {}", envelope.jobId(), dlqKey, e.getMessage());
    }
  }

  public void incrementActive() {
    activeCount.incrementAndGet();
  }

  public void decrementActive() {
    activeCount.decrementAndGet();
  }

  public void incrementCompleted() {
    completedCount.incrementAndGet();
  }

  public void incrementFailed() {
    failedCount.incrementAndGet();
  }

  @Override
  public Map<String, Object> getMetrics() {
    try (Jedis jedis = pool.getResource()) {
      Map<String, Object> metrics = new HashMap<>();
      metrics.put("waiting", jedis.llen(queueKey));
      metrics.put("active", activeCount.get());
      metrics.put("delayed", 0L);
      metrics.put("failed", failedCount.get());
      metrics.put("completed", completedCount.get());
      metrics.put("dlqWaiting", jedis.llen(dlqKey));
      return metrics;
    }
  }

  @Override
  @PreDestroy
  public void close() {
    pool.close();
  }
}
