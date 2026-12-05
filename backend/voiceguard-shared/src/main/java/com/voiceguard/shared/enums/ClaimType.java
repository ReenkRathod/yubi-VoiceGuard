package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ClaimType {
  FACTUAL("factual"),
  ACTION_COMPLETION("action_completion"),
  PERMISSION("permission"),
  TOOL_CONSISTENCY("tool_consistency");

  private final String value;

  ClaimType(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static ClaimType fromValue(String value) {
    for (ClaimType item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown ClaimType: " + value);
  }
}
