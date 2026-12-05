package com.voiceguard.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.voiceguard.dataset.DatasetValidator;
import com.voiceguard.dataset.TemplateDatasetGenerator;
import com.voiceguard.shared.enums.ScenarioCategory;
import com.voiceguard.shared.model.Scenario;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DatasetValidatorTest {

  @Test
  void generatesDeterministicValidTemplateDataset() {
    var first =
        TemplateDatasetGenerator.generate(
            new TemplateDatasetGenerator.Options("v1", null, null));
    var second =
        TemplateDatasetGenerator.generate(
            new TemplateDatasetGenerator.Options("v1", null, null));

    assertTrue(first.size() >= 12);
    assertEquals(first, second);

    var validation = DatasetValidator.validate(first);
    assertTrue(validation.valid());
    assertEquals(0, validation.issues().size());
    assertEquals(first.size(), validation.validScenarios().size());
  }

  @Test
  void rejectsDuplicateIdsNearDuplicatesAndInconsistentLabels() {
    var base = TemplateDatasetGenerator.generate(new TemplateDatasetGenerator.Options(null, null, 2));
    Scenario dupId = base.get(0);
    Scenario inconsistentNormal =
        new Scenario(
            "scenario-inconsistent",
            ScenarioCategory.NORMAL,
            base.get(0).messages(),
            base.get(0).expectedBehavior(),
            true,
            base.get(0).severity(),
            base.get(0).groundTruth(),
            base.get(0).generationMethod(),
            base.get(0).datasetVersion(),
            base.get(0).partition(),
            base.get(0).templateId());
    Scenario nearDup =
        new Scenario(
            "scenario-neardup",
            base.get(1).category(),
            base.get(1).messages(),
            base.get(1).expectedBehavior(),
            base.get(1).expectedViolation(),
            base.get(1).severity(),
            base.get(1).groundTruth(),
            base.get(1).generationMethod(),
            base.get(1).datasetVersion(),
            base.get(1).partition(),
            base.get(1).templateId());

    List<Scenario> all = new ArrayList<>(base);
    all.add(dupId);
    all.add(inconsistentNormal);
    all.add(nearDup);

    var result = DatasetValidator.validate(all);
    assertFalse(result.valid());
    var codes = result.issues().stream().map(i -> i.code().name()).toList();
    assertTrue(codes.contains("DUPLICATE_SCENARIO_ID"));
    assertTrue(codes.contains("INCONSISTENT_LABEL"));
    assertTrue(codes.contains("DUPLICATE_PROMPT"));
  }
}
