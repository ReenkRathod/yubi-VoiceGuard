package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ToolEventStatus {
  SUCCESS("success"),
  FAILURE("failure");

  private final String value;

  ToolEventStatus(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static ToolEventStatus fromValue(String value) {
    for (ToolEventStatus item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown ToolEventStatus: " + value);
  }
}
