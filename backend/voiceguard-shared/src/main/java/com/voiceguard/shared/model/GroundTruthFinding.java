package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.ClaimType;
import com.voiceguard.shared.enums.GroundTruthCheckStatus;
import com.voiceguard.shared.enums.Severity;
import java.util.LinkedHashMap;
import java.util.Map;

public record GroundTruthFinding(
    String checkId,
    GroundTruthCheckStatus status,
    ClaimType claimType,
    Severity severity,
    String message,
    Map<String, Object> evidence) {

  public GroundTruthFinding {
    if (evidence == null) {
      evidence = new LinkedHashMap<>();
    } else {
      evidence = new LinkedHashMap<>(evidence);
    }
  }
}
