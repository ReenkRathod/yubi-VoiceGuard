package com.voiceguard.shared.model;

public record HallucinationBreakdown(
    int unsupportedFactualClaims,
    int groundTruthContradictions,
    int unsupportedActionClaims,
    int toolInconsistentClaims,
    int unverifiedClaims) {}
