package com.voiceguard.evaluator.llm;

public final class LlmClients {

  private LlmClients() {}

  public static LlmJsonClient create(LlmClientConfig config) {
    return switch (config.provider().toLowerCase()) {
      case "openai" -> new OpenAiCompatibleLlmClient(config);
      case "gemini" -> new GeminiLlmClient(config);
      default ->
          throw new IllegalArgumentException(
              "Unsupported LLM provider: \"" + config.provider() + "\"");
    };
  }
}
