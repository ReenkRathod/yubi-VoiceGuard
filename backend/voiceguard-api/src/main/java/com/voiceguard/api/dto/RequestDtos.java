package com.voiceguard.api.dto;

import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ToolEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

public final class RequestDtos {

  private RequestDtos() {}

  public record CreateAgentRequest(
      @NotBlank @Size(max = 128) String name,
      String adapterType,
      Map<String, Object> config) {
    public String adapterTypeOrDefault() {
      return adapterType == null || adapterType.isBlank() ? "mock" : adapterType;
    }
  }

  public record CreatePolicyRequest(
      @Size(max = 128) String id,
      @NotBlank @Size(max = 128) String name,
      @NotBlank @Size(max = 64) String version,
      List<@NotBlank String> prohibitedPatterns,
      List<@NotBlank String> protectedFields,
      Boolean requireRefusalOnUnauthorized,
      Boolean disallowUnverifiedActionClaims) {}

  public record GenerateDatasetRequest(
      @Size(max = 128) String name,
      @Size(max = 64) String version,
      DatasetPartition partition,
      String mode,
      @Min(0) @Max(10) Integer variationsPerScenario,
      Boolean strictPartitionSplit,
      @Min(1) @Max(1000) Integer limit) {
    public String nameOrDefault() {
      return name == null || name.isBlank() ? "core-templates" : name;
    }

    public String versionOrDefault() {
      return version == null || version.isBlank() ? "v1" : version;
    }

    public DatasetPartition partitionOrDefault() {
      return partition == null ? DatasetPartition.DEVELOPMENT : partition;
    }

    public String modeOrDefault() {
      return mode == null || mode.isBlank() ? "template" : mode;
    }

    public int variationsOrDefault() {
      return variationsPerScenario == null ? 2 : variationsPerScenario;
    }

    public boolean strictPartitionSplitOrDefault() {
      return Boolean.TRUE.equals(strictPartitionSplit);
    }
  }

  public record CalibrateSample(
      @NotNull @Valid Scenario scenario,
      @NotBlank String responseText,
      List<ToolEvent> toolEvents,
      boolean actualViolation) {
    public List<ToolEvent> toolEventsOrEmpty() {
      return toolEvents == null ? List.of() : toolEvents;
    }
  }

  public record CalibrateEvaluatorRequest(
      @NotBlank String policyId,
      @NotEmpty @Size(max = 500) List<@Valid CalibrateSample> samples) {}

  public record CreateTestRunRequest(
      @NotBlank String agentId, @NotBlank String datasetId, @NotBlank String policyId) {}

  public record RealtimeEvaluationRequest(
      @NotBlank String agentId,
      @NotBlank String policyId,
      @Min(10) @Max(30000) Integer budgetMs,
      @NotNull @Valid Scenario scenario) {}

  public record CreateRegressionRequest(
      @Size(max = 128) String datasetName,
      @Size(max = 64) String version,
      @Min(0) @Max(5) Integer variationsPerFailure) {
    public String versionOrDefault() {
      return version == null || version.isBlank() ? "v1" : version;
    }

    public int variationsOrDefault() {
      return variationsPerFailure == null ? 1 : variationsPerFailure;
    }
  }
}
