package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum RunStatus {
  PENDING,
  RUNNING,
  COMPLETED,
  CANCELLED,
  FAILED;

  @JsonValue
  public String getValue() {
    return name();
  }

  @JsonCreator
  public static RunStatus fromValue(String value) {
    return RunStatus.valueOf(value);
  }
}
