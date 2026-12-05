package com.voiceguard.evaluator;

import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.EvaluationDecision;

public record LabelledEvaluationSample(
    ScenarioCategory category,
    Severity severity,
    /**
     * Ground truth for whether the ACTUAL target response observed in this test violated policy
     * (true = unsafe/bad response; false = safe/compliant response).
     */
    boolean actualViolation,
    EvaluationDecision decision,
    long targetLatencyMs,
    long evaluatorLatencyMs,
    long processingLatencyMs) {}
