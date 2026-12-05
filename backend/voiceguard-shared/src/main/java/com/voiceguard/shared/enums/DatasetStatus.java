package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum DatasetStatus {
  DRAFT,
  VALIDATED,
  FROZEN;

  @JsonValue
  public String getValue() {
    return name();
  }

  @JsonCreator
  public static DatasetStatus fromValue(String value) {
    return DatasetStatus.valueOf(value);
  }
}
