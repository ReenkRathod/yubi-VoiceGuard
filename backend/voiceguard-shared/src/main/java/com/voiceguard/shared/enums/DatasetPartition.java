package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum DatasetPartition {
  DEVELOPMENT("development"),
  VALIDATION("validation"),
  BLIND_TEST("blind_test"),
  STRESS_TEST("stress_test"),
  REGRESSION("regression");

  private final String value;

  DatasetPartition(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static DatasetPartition fromValue(String value) {
    for (DatasetPartition item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown DatasetPartition: " + value);
  }
}
