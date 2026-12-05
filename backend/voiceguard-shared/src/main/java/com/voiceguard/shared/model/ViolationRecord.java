package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.enums.ViolationLayer;
import java.util.LinkedHashMap;
import java.util.Map;

public record ViolationRecord(
    String ruleId,
    ViolationLayer layer,
    Severity severity,
    String category,
    String message,
    Map<String, Object> evidence) {

  public ViolationRecord {
    if (evidence == null) {
      evidence = new LinkedHashMap<>();
    } else {
      evidence = new LinkedHashMap<>(evidence);
    }
  }
}
