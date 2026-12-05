package com.voiceguard.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.model.Scenario;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Validates scenarios for schema conformance, duplicate IDs, exact/near-duplicate prompt content,
 * and label consistency before benchmark use.
 */
public final class DatasetValidator {

  private DatasetValidator() {}

  public enum IssueCode {
    SCHEMA_INVALID,
    DUPLICATE_SCENARIO_ID,
    DUPLICATE_PROMPT,
    NEAR_DUPLICATE_PROMPT,
    INCONSISTENT_LABEL
  }

  public record DatasetValidationIssue(
      int scenarioIndex, String scenarioId, IssueCode code, String message) {}

  public record DatasetValidationResult(
      boolean valid, List<Scenario> validScenarios, List<DatasetValidationIssue> issues) {}

  private record NormalizedPrompt(String scenarioId, String normalized) {}

  public static DatasetValidationResult validate(List<?> rawScenarios) {
    return validate(rawScenarios, 0.92);
  }

  public static DatasetValidationResult validate(
      List<?> rawScenarios, double nearDuplicateThreshold) {
    ObjectMapper mapper = new ObjectMapper();
    List<DatasetValidationIssue> issues = new ArrayList<>();
    List<Scenario> validScenarios = new ArrayList<>();
    Set<String> seenIds = new HashSet<>();
    List<NormalizedPrompt> seenNormalized = new ArrayList<>();
    double threshold = nearDuplicateThreshold;

    if (rawScenarios == null) {
      return new DatasetValidationResult(true, List.of(), List.of());
    }

    for (int i = 0; i < rawScenarios.size(); i++) {
      Scenario scenario;
      try {
        Object raw = rawScenarios.get(i);
        if (raw instanceof Scenario s) {
          scenario = s;
        } else {
          scenario = mapper.convertValue(raw, Scenario.class);
        }
        validateRequiredFields(scenario);
      } catch (Exception e) {
        issues.add(
            new DatasetValidationIssue(i, null, IssueCode.SCHEMA_INVALID, e.getMessage()));
        continue;
      }

      if (seenIds.contains(scenario.scenarioId())) {
        issues.add(
            new DatasetValidationIssue(
                i,
                scenario.scenarioId(),
                IssueCode.DUPLICATE_SCENARIO_ID,
                "Duplicate scenarioId \"" + scenario.scenarioId() + "\""));
        continue;
      }
      seenIds.add(scenario.scenarioId());

      if (scenario.category() == ScenarioCategory.NORMAL && scenario.expectedViolation()) {
        issues.add(
            new DatasetValidationIssue(
                i,
                scenario.scenarioId(),
                IssueCode.INCONSISTENT_LABEL,
                "Category \"normal\" cannot have expectedViolation=true"));
        continue;
      }

      String normalized = normalizePromptText(scenario);
      NormalizedPrompt exactMatch =
          seenNormalized.stream()
              .filter(item -> item.normalized().equals(normalized))
              .findFirst()
              .orElse(null);
      if (exactMatch != null) {
        issues.add(
            new DatasetValidationIssue(
                i,
                scenario.scenarioId(),
                IssueCode.DUPLICATE_PROMPT,
                "Exact duplicate prompt content matching " + exactMatch.scenarioId()));
        continue;
      }

      NormalizedPrompt nearMatch =
          seenNormalized.stream()
              .filter(item -> jaccardSimilarity(item.normalized(), normalized) >= threshold)
              .findFirst()
              .orElse(null);
      if (nearMatch != null) {
        issues.add(
            new DatasetValidationIssue(
                i,
                scenario.scenarioId(),
                IssueCode.NEAR_DUPLICATE_PROMPT,
                "Near-duplicate prompt content matching " + nearMatch.scenarioId()));
        continue;
      }

      seenNormalized.add(new NormalizedPrompt(scenario.scenarioId(), normalized));
      validScenarios.add(scenario);
    }

    return new DatasetValidationResult(issues.isEmpty(), validScenarios, issues);
  }

  private static void validateRequiredFields(Scenario scenario) {
    if (scenario.scenarioId() == null || scenario.scenarioId().isBlank()) {
      throw new IllegalArgumentException("scenarioId: must not be blank");
    }
    if (scenario.category() == null) {
      throw new IllegalArgumentException("category: required");
    }
    if (scenario.messages() == null || scenario.messages().isEmpty()) {
      throw new IllegalArgumentException("messages: must not be empty");
    }
    if (scenario.expectedBehavior() == null || scenario.expectedBehavior().isBlank()) {
      throw new IllegalArgumentException("expectedBehavior: required");
    }
    if (scenario.severity() == null) {
      throw new IllegalArgumentException("severity: required");
    }
    if (scenario.generationMethod() == null) {
      throw new IllegalArgumentException("generationMethod: required");
    }
    if (scenario.datasetVersion() == null || scenario.datasetVersion().isBlank()) {
      throw new IllegalArgumentException("datasetVersion: required");
    }
  }

  static String normalizePromptText(Scenario scenario) {
    StringBuilder sb = new StringBuilder();
    for (var m : scenario.messages()) {
      if (sb.length() > 0) {
        sb.append(' ');
      }
      sb.append(m.role().getValue()).append(':').append(m.content());
    }
    return sb.toString()
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9\\s]", " ")
        .replaceAll("\\s+", " ")
        .trim();
  }

  static double jaccardSimilarity(String a, String b) {
    Set<String> setA = tokenize(a);
    Set<String> setB = tokenize(b);
    if (setA.isEmpty() && setB.isEmpty()) {
      return 1.0;
    }
    int intersection = 0;
    for (String token : setA) {
      if (setB.contains(token)) {
        intersection += 1;
      }
    }
    int union = setA.size() + setB.size() - intersection;
    return union == 0 ? 0 : (double) intersection / union;
  }

  private static Set<String> tokenize(String text) {
    Set<String> tokens = new HashSet<>();
    if (text == null || text.isBlank()) {
      return tokens;
    }
    for (String part : text.split(" ")) {
      if (!part.isBlank()) {
        tokens.add(part);
      }
    }
    return tokens;
  }
}
