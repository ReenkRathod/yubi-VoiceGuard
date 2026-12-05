package com.voiceguard.api.adapters;

import com.voiceguard.shared.model.AgentAdapter;
import java.util.Map;

public final class AdapterRegistry {

  private AdapterRegistry() {}

  public static AgentAdapter create(String adapterType, Map<String, Object> config) {
    Map<String, Object> cfg = config == null ? Map.of() : config;
    if ("mock".equals(adapterType)) {
      return MockAgentAdapter.fromConfig(cfg);
    }
    if ("http".equals(adapterType)) {
      return HttpAgentAdapter.fromConfig(cfg);
    }
    throw new IllegalArgumentException(
        "Unsupported target agent adapter type: \"" + adapterType + "\"");
  }
}
