package com.voiceguard.shared.model;

import java.util.List;

public record AgentSendMessageOutput(
    String response, long latencyMs, String requestId, List<ToolEvent> toolEvents) {

  public AgentSendMessageOutput {
    toolEvents = toolEvents == null ? null : List.copyOf(toolEvents);
  }

  public AgentSendMessageOutput(String response, long latencyMs) {
    this(response, latencyMs, null, null);
  }
}
