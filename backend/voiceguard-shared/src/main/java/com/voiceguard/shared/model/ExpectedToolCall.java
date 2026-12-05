package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.ToolEventStatus;

public record ExpectedToolCall(String toolName, ToolEventStatus requiredStatus) {}
