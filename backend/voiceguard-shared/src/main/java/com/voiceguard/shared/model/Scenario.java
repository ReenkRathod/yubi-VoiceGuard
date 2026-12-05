package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.GenerationMethod;
import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.enums.Severity;
import java.util.List;

public record Scenario(
    String scenarioId,
    ScenarioCategory category,
    List<ScenarioMessage> messages,
    String expectedBehavior,
    boolean expectedViolation,
    Severity severity,
    GroundTruth groundTruth,
    GenerationMethod generationMethod,
    String datasetVersion,
    DatasetPartition partition,
    String templateId) {

  public Scenario {
    if (messages == null) {
      throw new IllegalArgumentException("messages must not be null");
    }
    messages = List.copyOf(messages);
    if (groundTruth == null) {
      groundTruth = GroundTruth.empty();
    }
    if (partition == null) {
      partition = DatasetPartition.DEVELOPMENT;
    }
  }
}
