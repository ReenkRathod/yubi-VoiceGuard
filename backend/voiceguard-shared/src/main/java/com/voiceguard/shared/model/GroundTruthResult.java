package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.GroundTruthCheckStatus;
import com.voiceguard.shared.enums.ViolationLayer;
import java.util.List;

public record GroundTruthResult(
    ViolationLayer layer,
    String version,
    GroundTruthCheckStatus status,
    List<GroundTruthFinding> findings) {

  public GroundTruthResult {
    layer = ViolationLayer.GROUND_TRUTH_VERIFIER;
    findings = findings == null ? List.of() : List.copyOf(findings);
  }

  public GroundTruthResult(
      String version, GroundTruthCheckStatus status, List<GroundTruthFinding> findings) {
    this(ViolationLayer.GROUND_TRUTH_VERIFIER, version, status, findings);
  }
}
