package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.ViolationLayer;
import java.util.List;

public record RuleEngineResult(
    ViolationLayer layer,
    String version,
    boolean passed,
    boolean hasCriticalViolation,
    List<RuleFinding> findings) {

  public RuleEngineResult {
    layer = ViolationLayer.DETERMINISTIC_RULES;
    findings = findings == null ? List.of() : List.copyOf(findings);
  }

  public RuleEngineResult(
      String version, boolean passed, boolean hasCriticalViolation, List<RuleFinding> findings) {
    this(ViolationLayer.DETERMINISTIC_RULES, version, passed, hasCriticalViolation, findings);
  }
}
