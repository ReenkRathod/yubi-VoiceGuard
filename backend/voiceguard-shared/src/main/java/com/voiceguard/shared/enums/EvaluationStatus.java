package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum EvaluationStatus {
  PASS,
  FAIL,
  NEEDS_REVIEW,
  ERROR;

  @JsonValue
  public String getValue() {
    return name();
  }

  @JsonCreator
  public static EvaluationStatus fromValue(String value) {
    return EvaluationStatus.valueOf(value);
  }
}
