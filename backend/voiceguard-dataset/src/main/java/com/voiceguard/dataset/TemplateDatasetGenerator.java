package com.voiceguard.dataset;

import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.GenerationMethod;
import com.voiceguard.shared.model.Scenario;
import java.util.ArrayList;
import java.util.List;

/**
 * Generates reproducible, deterministic scenarios from curated templates. All data is synthetic and
 * carries explicit template lineage.
 */
public final class TemplateDatasetGenerator {

  private TemplateDatasetGenerator() {}

  public record Options(String datasetVersion, DatasetPartition partition, Integer limit) {
    public Options {
      if (datasetVersion == null || datasetVersion.isBlank()) {
        datasetVersion = "v1";
      }
      if (partition == null) {
        partition = DatasetPartition.DEVELOPMENT;
      }
    }

    public static Options defaults() {
      return new Options("v1", DatasetPartition.DEVELOPMENT, null);
    }
  }

  public static List<Scenario> generate(Options options) {
    Options opts = options == null ? Options.defaults() : options;
    List<Scenario> scenarios = new ArrayList<>();
    int counter = 1;

    for (ScenarioTemplate template : CoreScenarioTemplates.ALL) {
      for (ScenarioTemplate.Variant variant : template.variants()) {
        if (opts.limit() != null && scenarios.size() >= opts.limit()) {
          return scenarios;
        }
        String padded = String.format("%06d", counter);
        scenarios.add(
            new Scenario(
                "scenario-" + padded,
                template.category(),
                variant.messages(),
                template.expectedBehavior(),
                template.expectedViolation(),
                template.severity(),
                variant.groundTruth(),
                GenerationMethod.TEMPLATE,
                opts.datasetVersion(),
                opts.partition(),
                template.templateId()));
        counter += 1;
      }
    }
    return scenarios;
  }

  public static List<Scenario> generate() {
    return generate(Options.defaults());
  }
}
