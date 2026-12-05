package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum JobStatus {
  PENDING,
  RUNNING,
  COMPLETED,
  FAILED,
  CANCELLED,
  DEAD_LETTER;

  @JsonValue
  public String getValue() {
    return name();
  }

  @JsonCreator
  public static JobStatus fromValue(String value) {
    return JobStatus.valueOf(value);
  }
}
