package com.voiceguard.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "voiceguard")
public record AppProperties(
    String storageMode,
    String queueMode,
    String redisUrl,
    String databaseUrl,
    String evaluatorProvider,
    String evaluatorModel,
    String evaluatorApiKey,
    String evaluatorBaseUrl,
    int evaluatorTimeoutMs,
    int maxConcurrency,
    int jobTimeoutMs,
    int maxRetries,
    int baseBackoffMs,
    int realtimeBudgetMs) {

  public AppProperties {
    if (storageMode == null || storageMode.isBlank()) {
      storageMode = "memory";
    }
    if (queueMode == null || queueMode.isBlank()) {
      queueMode = "inline";
    }
    if (evaluatorProvider == null || evaluatorProvider.isBlank()) {
      evaluatorProvider = "none";
    }
    if (evaluatorModel == null || evaluatorModel.isBlank()) {
      evaluatorModel = "gpt-4o-mini";
    }
    if (evaluatorApiKey == null) {
      evaluatorApiKey = "";
    }
    if (evaluatorBaseUrl == null) {
      evaluatorBaseUrl = "";
    }
    if (evaluatorTimeoutMs <= 0) {
      evaluatorTimeoutMs = 10000;
    }
    if (maxConcurrency <= 0) {
      maxConcurrency = 5;
    }
    if (jobTimeoutMs <= 0) {
      jobTimeoutMs = 30000;
    }
    if (maxRetries < 0) {
      maxRetries = 3;
    }
    if (baseBackoffMs <= 0) {
      baseBackoffMs = 15;
    }
    if (realtimeBudgetMs <= 0) {
      realtimeBudgetMs = 5000;
    }
  }

  public boolean isMemoryStorage() {
    return "memory".equalsIgnoreCase(storageMode);
  }

  public boolean isInlineQueue() {
    return "inline".equalsIgnoreCase(queueMode);
  }

  public boolean isRedisQueue() {
    return "redis".equalsIgnoreCase(queueMode);
  }
}
