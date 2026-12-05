package com.voiceguard.shared.model;

public interface AgentAdapter {

  String getAdapterType();

  AgentSendMessageOutput sendMessage(AgentSendMessageInput input) throws Exception;
}
