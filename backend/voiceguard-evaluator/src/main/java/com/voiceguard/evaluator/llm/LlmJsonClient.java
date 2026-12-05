package com.voiceguard.evaluator.llm;

public interface LlmJsonClient {

  String getProvider();

  String getModel();

  String completeJson(LlmCompletionRequest request) throws Exception;

  record LlmCompletionRequest(
      String systemPrompt, String userPrompt, Double temperature, Integer timeoutMs) {}
}
