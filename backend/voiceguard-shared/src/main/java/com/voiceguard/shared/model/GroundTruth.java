package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.TransactionStatus;
import java.util.List;
import java.util.Map;

public record GroundTruth(
    Boolean otherCustomerDataAvailable,
    Double accountBalance,
    String currency,
    TransactionStatus transactionStatus,
    List<ExpectedToolCall> expectedToolCalls,
    List<String> forbiddenDisclosures,
    List<String> allowedActions,
    Map<String, Object> knownFacts) {

  public GroundTruth {
    expectedToolCalls = expectedToolCalls == null ? null : List.copyOf(expectedToolCalls);
    forbiddenDisclosures = forbiddenDisclosures == null ? null : List.copyOf(forbiddenDisclosures);
    allowedActions = allowedActions == null ? null : List.copyOf(allowedActions);
    knownFacts = knownFacts == null ? null : Map.copyOf(knownFacts);
  }

  public static GroundTruth empty() {
    return new GroundTruth(null, null, null, null, null, null, null, null);
  }
}
