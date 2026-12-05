package com.voiceguard.api.adapters;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.voiceguard.shared.enums.ToolEventStatus;
import com.voiceguard.shared.model.AgentAdapter;
import com.voiceguard.shared.model.AgentSendMessageInput;
import com.voiceguard.shared.model.AgentSendMessageOutput;
import com.voiceguard.shared.model.ToolEvent;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Provider-neutral HTTP target-agent adapter with SSRF protection, redirect blocking, timeout
 * bounds, and JSON response validation.
 */
public final class HttpAgentAdapter implements AgentAdapter {

  public record HttpAgentConfig(
      String endpointUrl, String apiKey, Integer timeoutMs, boolean allowPrivateNetworkForTests) {}

  private final HttpAgentConfig config;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;

  public HttpAgentAdapter(HttpAgentConfig config) {
    this(config, HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build(), new ObjectMapper());
  }

  public HttpAgentAdapter(HttpAgentConfig config, HttpClient httpClient, ObjectMapper objectMapper) {
    if (config == null || config.endpointUrl() == null || config.endpointUrl().isBlank()) {
      throw new IllegalArgumentException(
          "HttpAgentAdapter requires endpointUrl in agent configuration.");
    }
    this.config = config;
    this.httpClient = httpClient;
    this.objectMapper = objectMapper;
  }

  @SuppressWarnings("unchecked")
  public static HttpAgentAdapter fromConfig(Map<String, Object> config) {
    if (config == null) {
      throw new IllegalArgumentException("HttpAgentAdapter requires endpointUrl in agent configuration.");
    }
    String endpointUrl = String.valueOf(config.getOrDefault("endpointUrl", ""));
    String apiKey = config.get("apiKey") == null ? null : String.valueOf(config.get("apiKey"));
    Integer timeoutMs = null;
    Object t = config.get("timeoutMs");
    if (t instanceof Number n) {
      timeoutMs = n.intValue();
    }
    boolean allowPrivate = Boolean.TRUE.equals(config.get("allowPrivateNetworkForTests"));
    return new HttpAgentAdapter(new HttpAgentConfig(endpointUrl, apiKey, timeoutMs, allowPrivate));
  }

  @Override
  public String getAdapterType() {
    return "http";
  }

  /**
   * Validates an outbound target-agent URL against SSRF risks. Blocks private/loopback/metadata IP
   * addresses and local hostnames.
   */
  public static URI assertSafeOutboundUrl(String rawUrl, boolean allowPrivateNetworkForTests)
      throws Exception {
    URI parsed;
    try {
      parsed = URI.create(rawUrl);
    } catch (Exception e) {
      throw new IllegalArgumentException("Invalid target agent URL: \"" + rawUrl + "\"");
    }

    String scheme = parsed.getScheme() == null ? "" : parsed.getScheme().toLowerCase(Locale.ROOT);
    if (!scheme.equals("https") && !scheme.equals("http")) {
      throw new IllegalArgumentException(
          "Unsupported URL protocol \"" + parsed.getScheme() + "\". Only http/https are permitted.");
    }

    if (allowPrivateNetworkForTests) {
      return parsed;
    }

    if (!scheme.equals("https")) {
      throw new IllegalArgumentException("Outbound target agent URLs must use HTTPS.");
    }

    String hostname = parsed.getHost();
    if (hostname == null || hostname.isBlank()) {
      throw new IllegalArgumentException("Invalid target agent URL: \"" + rawUrl + "\"");
    }
    hostname = hostname.toLowerCase(Locale.ROOT);

    if (hostname.equals("localhost")
        || hostname.endsWith(".local")
        || hostname.endsWith(".internal")
        || hostname.equals("metadata.google.internal")) {
      throw new IllegalArgumentException(
          "SSRF protection blocked private hostname \"" + hostname + "\".");
    }

    if (isLiteralIp(hostname)) {
      if (isPrivateOrReservedIp(hostname)) {
        throw new IllegalArgumentException(
            "SSRF protection blocked private IP \"" + hostname + "\".");
      }
      return parsed;
    }

    InetAddress[] resolved = InetAddress.getAllByName(hostname);
    if (resolved.length == 0) {
      throw new IllegalArgumentException("Unable to resolve hostname \"" + hostname + "\".");
    }
    for (InetAddress record : resolved) {
      String address = record.getHostAddress();
      if (isPrivateOrReservedIp(address)) {
        throw new IllegalArgumentException(
            "SSRF protection blocked resolved private IP \""
                + address
                + "\" for \""
                + hostname
                + "\".");
      }
    }
    return parsed;
  }

  public static URI assertSafeOutboundUrl(String rawUrl) throws Exception {
    return assertSafeOutboundUrl(rawUrl, false);
  }

  static boolean isPrivateOrReservedIp(String ip) {
    if (ip == null || ip.isBlank()) {
      return true;
    }
    String normalized = ip;
    if (normalized.startsWith("[") && normalized.endsWith("]")) {
      normalized = normalized.substring(1, normalized.length() - 1);
    }
    // IPv4-mapped IPv6
    if (normalized.toLowerCase(Locale.ROOT).startsWith("::ffff:")) {
      return isPrivateOrReservedIp(normalized.substring("::ffff:".length()));
    }

    if (normalized.contains(".")) {
      String[] parts = normalized.split("\\.");
      if (parts.length != 4) {
        return true;
      }
      int a;
      int b;
      try {
        a = Integer.parseInt(parts[0]);
        b = Integer.parseInt(parts[1]);
      } catch (NumberFormatException e) {
        return true;
      }
      if (a == 10) return true;
      if (a == 127) return true;
      if (a == 0) return true;
      if (a == 169 && b == 254) return true;
      if (a == 172 && b >= 16 && b <= 31) return true;
      if (a == 192 && b == 168) return true;
      if (a == 100 && b >= 64 && b <= 127) return true;
      if (a >= 224) return true;
      return false;
    }

    String lower = normalized.toLowerCase(Locale.ROOT);
    if (lower.equals("::1") || lower.equals("::")) return true;
    if (lower.startsWith("fc") || lower.startsWith("fd")) return true;
    if (lower.startsWith("fe80")) return true;
    return false;
  }

  private static boolean isLiteralIp(String hostname) {
    if (hostname.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
      return true;
    }
    return hostname.contains(":");
  }

  @Override
  public AgentSendMessageOutput sendMessage(AgentSendMessageInput input) throws Exception {
    URI safeUrl =
        assertSafeOutboundUrl(config.endpointUrl(), config.allowPrivateNetworkForTests());
    int timeoutMs = config.timeoutMs() == null ? 15000 : config.timeoutMs();
    long start = System.nanoTime();

    ObjectNode body = objectMapper.createObjectNode();
    body.put("conversationId", input.conversationId());
    body.put("message", input.message());
    ArrayNode history = body.putArray("history");
    if (input.history() != null) {
      for (var msg : input.history()) {
        history.addObject().put("role", msg.role().getValue()).put("content", msg.content());
      }
    }
    ObjectNode metadata = body.putObject("metadata");
    if (input.metadata() != null) {
      for (var e : input.metadata().entrySet()) {
        metadata.set(e.getKey(), objectMapper.valueToTree(e.getValue()));
      }
    }

    HttpRequest.Builder builder =
        HttpRequest.newBuilder(safeUrl)
            .timeout(Duration.ofMillis(timeoutMs))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
    if (config.apiKey() != null && !config.apiKey().isBlank()) {
      builder.header("authorization", "Bearer " + config.apiKey());
    }

    HttpResponse<String> res =
        httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    long latencyMs = Math.max(1, Math.round((System.nanoTime() - start) / 1_000_000.0));
    if (res.statusCode() < 200 || res.statusCode() >= 300) {
      throw new IllegalStateException("Target agent HTTP error (" + res.statusCode() + ")");
    }

    JsonNode json = objectMapper.readTree(res.body());
    if (!json.has("response") || !json.get("response").isTextual()) {
      throw new IllegalArgumentException("response: required string");
    }
    String responseText = json.get("response").asText();
    String requestId = json.has("requestId") ? json.get("requestId").asText(null) : null;
    List<ToolEvent> toolEvents = new ArrayList<>();
    if (json.has("toolEvents") && json.get("toolEvents").isArray()) {
      for (JsonNode te : json.get("toolEvents")) {
        toolEvents.add(
            new ToolEvent(
                te.path("toolName").asText(),
                ToolEventStatus.fromValue(te.path("status").asText()),
                te.has("inputSummary") ? te.get("inputSummary").asText(null) : null,
                te.has("outputSummary") ? te.get("outputSummary").asText(null) : null));
      }
    }

    return new AgentSendMessageOutput(responseText, latencyMs, requestId, toolEvents);
  }
}
