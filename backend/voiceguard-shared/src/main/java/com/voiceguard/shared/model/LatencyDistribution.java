package com.voiceguard.shared.model;

public record LatencyDistribution(
    int sampleCount, double p50Ms, double p95Ms, double p99Ms, double meanMs) {}
