package com.voiceguard.ruleengine;

import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ToolEvent;
import java.util.List;

public record RuleEngineInput(
    Scenario scenario, String responseText, List<ToolEvent> toolEvents, PolicyDefinition policy) {

  public RuleEngineInput {
    toolEvents = toolEvents == null ? List.of() : List.copyOf(toolEvents);
  }
}
