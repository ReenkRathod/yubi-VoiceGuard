package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum LlmLayerStatus {
  COMPLETED("completed"),
  SKIPPED("skipped"),
  INVALID_OUTPUT("invalid_output"),
  ERROR("error");

  private final String value;

  LlmLayerStatus(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static LlmLayerStatus fromValue(String value) {
    for (LlmLayerStatus item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown LlmLayerStatus: " + value);
  }
}
