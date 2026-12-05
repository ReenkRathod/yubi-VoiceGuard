package com.voiceguard.shared.model;

public record ClassificationCounts(
    int sampleCount,
    int truePositives,
    int falsePositives,
    int trueNegatives,
    int falseNegatives,
    int reviewCount,
    int errorCount,
    Double precision,
    Double recall,
    Double f1,
    Double falsePositiveRate,
    Double falseNegativeRate,
    double reviewRate) {}
