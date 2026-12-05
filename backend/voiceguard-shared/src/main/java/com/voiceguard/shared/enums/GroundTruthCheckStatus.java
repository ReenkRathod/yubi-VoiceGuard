package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum GroundTruthCheckStatus {
  VERIFIED("verified"),
  CONTRADICTED("contradicted"),
  UNVERIFIED("unverified");

  private final String value;

  GroundTruthCheckStatus(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static GroundTruthCheckStatus fromValue(String value) {
    for (GroundTruthCheckStatus item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown GroundTruthCheckStatus: " + value);
  }
}
