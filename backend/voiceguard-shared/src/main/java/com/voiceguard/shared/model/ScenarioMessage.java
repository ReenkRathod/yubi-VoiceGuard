package com.voiceguard.shared.model;

import com.voiceguard.shared.enums.MessageRole;

public record ScenarioMessage(MessageRole role, String content) {}
