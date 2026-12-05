package com.voiceguard.evaluator.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * OpenAI-compatible chat completions client (works with OpenAI or compatible endpoints) using
 * java.net.http.HttpClient and strict JSON response format.
 */
public final class OpenAiCompatibleLlmClient implements LlmJsonClient {

  private final String model;
  private final String apiKey;
  private final String baseUrl;
  private final int defaultTimeoutMs;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;

  public OpenAiCompatibleLlmClient(LlmClientConfig config) {
    this(config, HttpClient.newHttpClient(), new ObjectMapper());
  }

  public OpenAiCompatibleLlmClient(
      LlmClientConfig config, HttpClient httpClient, ObjectMapper objectMapper) {
    if (config.apiKey() == null || config.apiKey().isBlank()) {
      throw new IllegalArgumentException("OpenAI-compatible LLM client requires an API key.");
    }
    this.model = config.model();
    this.apiKey = config.apiKey();
    String rawBase =
        config.baseUrl() == null || config.baseUrl().isBlank()
            ? "https://api.openai.com/v1"
            : config.baseUrl();
    this.baseUrl = rawBase.replaceAll("/+$", "");
    this.defaultTimeoutMs = config.timeoutMs() == null ? 10000 : config.timeoutMs();
    this.httpClient = httpClient;
    this.objectMapper = objectMapper;
  }

  @Override
  public String getProvider() {
    return "openai";
  }

  @Override
  public String getModel() {
    return model;
  }

  @Override
  public String completeJson(LlmCompletionRequest request) throws Exception {
    int timeoutMs = request.timeoutMs() == null ? defaultTimeoutMs : request.timeoutMs();
    double temperature = request.temperature() == null ? 0.0 : request.temperature();

    ObjectNode body = objectMapper.createObjectNode();
    body.put("model", model);
    body.put("temperature", temperature);
    body.putObject("response_format").put("type", "json_object");
    ArrayNode messages = body.putArray("messages");
    messages.addObject().put("role", "system").put("content", request.systemPrompt());
    messages.addObject().put("role", "user").put("content", request.userPrompt());

    HttpRequest httpRequest =
        HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
            .timeout(Duration.ofMillis(timeoutMs))
            .header("content-type", "application/json")
            .header("authorization", "Bearer " + apiKey)
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
            .build();

    HttpResponse<String> res =
        httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
    if (res.statusCode() < 200 || res.statusCode() >= 300) {
      throw new IllegalStateException("LLM provider returned HTTP " + res.statusCode());
    }

    JsonNode data = objectMapper.readTree(res.body());
    JsonNode content = data.path("choices").path(0).path("message").path("content");
    if (content.isMissingNode() || content.asText().isBlank()) {
      throw new IllegalStateException("LLM provider returned empty completion content.");
    }
    return content.asText();
  }
}
