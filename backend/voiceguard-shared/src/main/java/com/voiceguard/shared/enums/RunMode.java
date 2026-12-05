package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum RunMode {
  BATCH,
  REALTIME;

  @JsonValue
  public String getValue() {
    return name();
  }

  @JsonCreator
  public static RunMode fromValue(String value) {
    return RunMode.valueOf(value);
  }
}
