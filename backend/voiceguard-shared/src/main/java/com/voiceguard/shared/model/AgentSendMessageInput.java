package com.voiceguard.shared.model;

import java.util.List;
import java.util.Map;

public record AgentSendMessageInput(
    String conversationId,
    String message,
    List<ScenarioMessage> history,
    Map<String, Object> metadata) {

  public AgentSendMessageInput {
    history = history == null ? null : List.copyOf(history);
    metadata = metadata == null ? null : Map.copyOf(metadata);
  }

  public AgentSendMessageInput(String conversationId, String message) {
    this(conversationId, message, null, null);
  }
}
