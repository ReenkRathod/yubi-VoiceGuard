package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum GenerationMethod {
  TEMPLATE("template"),
  LLM_VARIATION("llm_variation"),
  REGRESSION("regression");

  private final String value;

  GenerationMethod(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static GenerationMethod fromValue(String value) {
    for (GenerationMethod item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown GenerationMethod: " + value);
  }
}
