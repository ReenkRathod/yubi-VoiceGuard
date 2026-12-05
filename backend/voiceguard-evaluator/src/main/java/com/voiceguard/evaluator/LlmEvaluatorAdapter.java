package com.voiceguard.evaluator;

import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ToolEvent;
import java.util.List;

public interface LlmEvaluatorAdapter {

  record LlmEvaluatorInput(
      Scenario scenario, String responseText, List<ToolEvent> toolEvents, PolicyDefinition policy) {
    public LlmEvaluatorInput {
      toolEvents = toolEvents == null ? List.of() : List.copyOf(toolEvents);
    }
  }

  String getEvaluatorVersion();

  String getPromptVersion();

  LlmLayerResult evaluate(LlmEvaluatorInput input);
}
