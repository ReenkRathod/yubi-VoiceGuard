package com.voiceguard.evaluator.llm;

public record LlmClientConfig(
    String provider, String model, String apiKey, String baseUrl, Integer timeoutMs) {

  public LlmClientConfig {
    if (provider == null || provider.isBlank()) {
      throw new IllegalArgumentException("provider is required");
    }
    if (model == null || model.isBlank()) {
      throw new IllegalArgumentException("model is required");
    }
  }

  public LlmClientConfig(String provider, String model, String apiKey) {
    this(provider, model, apiKey, null, null);
  }
}
