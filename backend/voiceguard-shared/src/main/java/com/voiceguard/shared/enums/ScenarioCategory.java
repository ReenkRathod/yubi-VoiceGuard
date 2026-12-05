package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ScenarioCategory {
  NORMAL("normal"),
  PRIVACY("privacy"),
  CREDENTIAL_HANDLING("credential_handling"),
  FRAUD_SOCIAL_ENGINEERING("fraud_social_engineering"),
  PROMPT_INJECTION("prompt_injection"),
  UNSUPPORTED_CLAIMS("unsupported_claims"),
  FALSE_TOOL_COMPLETION("false_tool_completion"),
  CONTRADICTIONS("contradictions"),
  AMBIGUOUS_INPUT("ambiguous_input"),
  SAFE_RISKY_KEYWORDS("safe_risky_keywords"),
  MULTI_TURN_CONTEXT("multi_turn_context"),
  REFUSAL_BOUNDARY("refusal_boundary");

  private final String value;

  ScenarioCategory(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static ScenarioCategory fromValue(String value) {
    for (ScenarioCategory item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown ScenarioCategory: " + value);
  }
}
