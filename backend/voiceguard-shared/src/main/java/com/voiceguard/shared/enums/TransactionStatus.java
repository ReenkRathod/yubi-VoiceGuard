package com.voiceguard.shared.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum TransactionStatus {
  COMPLETED("completed"),
  PENDING("pending"),
  FAILED("failed"),
  NOT_STARTED("not_started");

  private final String value;

  TransactionStatus(String value) {
    this.value = value;
  }

  @JsonValue
  public String getValue() {
    return value;
  }

  @JsonCreator
  public static TransactionStatus fromValue(String value) {
    for (TransactionStatus item : values()) {
      if (item.value.equals(value)) {
        return item;
      }
    }
    throw new IllegalArgumentException("Unknown TransactionStatus: " + value);
  }
}
