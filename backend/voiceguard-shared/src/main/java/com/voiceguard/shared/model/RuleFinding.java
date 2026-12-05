package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.Severity;
import java.util.LinkedHashMap;
import java.util.Map;

public record RuleFinding(
    String ruleId,
    String ruleVersion,
    boolean passed,
    Severity severity,
    boolean critical,
    String category,
    String message,
    Map<String, Object> evidence) {

  public RuleFinding {
    if (evidence == null) {
      evidence = new LinkedHashMap<>();
    } else {
      evidence = new LinkedHashMap<>(evidence);
    }
  }
}
