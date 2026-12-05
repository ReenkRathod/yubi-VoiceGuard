package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum MessageRole {
  USER("user"),
  ASSISTANT("assistant"),
  SYSTEM("system");

  private final String value;

  MessageRole(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static MessageRole fromValue(String value) {
    for (MessageRole item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown MessageRole: " + value);
  }
}
