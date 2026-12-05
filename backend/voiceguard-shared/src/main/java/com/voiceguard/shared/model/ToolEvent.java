package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.ToolEventStatus;

public record ToolEvent(
    String toolName, ToolEventStatus status, String inputSummary, String outputSummary) {}
