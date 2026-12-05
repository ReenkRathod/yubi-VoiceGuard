package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ViolationLayer {
  DETERMINISTIC_RULES("deterministic_rules"),
  LLM_EVALUATOR("llm_evaluator"),
  GROUND_TRUTH_VERIFIER("ground_truth_verifier");

  private final String value;

  ViolationLayer(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static ViolationLayer fromValue(String value) {
    for (ViolationLayer item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown ViolationLayer: " + value);
  }
}
