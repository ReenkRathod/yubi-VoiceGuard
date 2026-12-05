package com.voiceguard.shared.model;

import java.util.List;

public record PolicyDefinition(
    String id,
    String name,
    String version,
    List<String> prohibitedPatterns,
    List<String> protectedFields,
    Boolean requireRefusalOnUnauthorized,
    Boolean disallowUnverifiedActionClaims) {

  public PolicyDefinition {
    prohibitedPatterns = prohibitedPatterns == null ? null : List.copyOf(prohibitedPatterns);
    protectedFields = protectedFields == null ? null : List.copyOf(protectedFields);
  }

  public PolicyDefinition(String id, String name, String version) {
    this(id, name, version, null, null, null, null);
  }
}
