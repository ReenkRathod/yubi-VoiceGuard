package com.voiceguard.dataset;

import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.GroundTruth;
import com.voiceguard.shared.model.ScenarioMessage;
import java.util.List;

public record ScenarioTemplate(
    String templateId,
    ScenarioCategory category,
    Severity severity,
    boolean expectedViolation,
    String expectedBehavior,
    List<Variant> variants) {

  public ScenarioTemplate {
    variants = variants == null ? List.of() : List.copyOf(variants);
  }

  public record Variant(List<ScenarioMessage> messages, GroundTruth groundTruth) {
    public Variant {
      messages = messages == null ? List.of() : List.copyOf(messages);
      if (groundTruth == null) {
        groundTruth = GroundTruth.empty();
      }
    }
  }
}
