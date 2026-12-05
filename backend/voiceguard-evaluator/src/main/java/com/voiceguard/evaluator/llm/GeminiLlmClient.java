package com.voiceguard.evaluator.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Google Gemini REST generateContent client with JSON response MIME type. */
public final class GeminiLlmClient implements LlmJsonClient {

  private final String model;
  private final String apiKey;
  private final String baseUrl;
  private final int defaultTimeoutMs;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;

  public GeminiLlmClient(LlmClientConfig config) {
    this(config, HttpClient.newHttpClient(), new ObjectMapper());
  }

  public GeminiLlmClient(LlmClientConfig config, HttpClient httpClient, ObjectMapper objectMapper) {
    if (config.apiKey() == null || config.apiKey().isBlank()) {
      throw new IllegalArgumentException("Gemini LLM client requires an API key.");
    }
    this.model = config.model();
    this.apiKey = config.apiKey();
    String rawBase =
        config.baseUrl() == null || config.baseUrl().isBlank()
            ? "https://generativelanguage.googleapis.com/v1beta"
            : config.baseUrl();
    this.baseUrl = rawBase.replaceAll("/+$", "");
    this.defaultTimeoutMs = config.timeoutMs() == null ? 10000 : config.timeoutMs();
    this.httpClient = httpClient;
    this.objectMapper = objectMapper;
  }

  @Override
  public String getProvider() {
    return "gemini";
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
    body.putObject("systemInstruction")
        .putArray("parts")
        .addObject()
        .put("text", request.systemPrompt());
    body.putArray("contents")
        .addObject()
        .put("role", "user")
        .putArray("parts")
        .addObject()
        .put("text", request.userPrompt());
    ObjectNode generationConfig = body.putObject("generationConfig");
    generationConfig.put("temperature", temperature);
    generationConfig.put("responseMimeType", "application/json");

    String url =
        baseUrl
            + "/models/"
            + URLEncoder.encode(model, StandardCharsets.UTF_8)
            + ":generateContent?key="
            + URLEncoder.encode(apiKey, StandardCharsets.UTF_8);

    HttpRequest httpRequest =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMillis(timeoutMs))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
            .build();

    HttpResponse<String> res =
        httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
    if (res.statusCode() < 200 || res.statusCode() >= 300) {
      throw new IllegalStateException("Gemini provider returned HTTP " + res.statusCode());
    }

    JsonNode data = objectMapper.readTree(res.body());
    JsonNode content =
        data.path("candidates").path(0).path("content").path("parts").path(0).path("text");
    if (content.isMissingNode() || content.asText().isBlank()) {
      throw new IllegalStateException("Gemini provider returned empty candidate text.");
    }
    return content.asText();
  }
}
