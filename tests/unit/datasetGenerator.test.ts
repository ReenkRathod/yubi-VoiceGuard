import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { generateTemplateDataset, validateDataset } from "../../packages/dataset-generator/src/index.js";

describe("dataset-generator", () => {
  it("generates a deterministic, valid template dataset across categories", () => {
    const first = generateTemplateDataset({ datasetVersion: "v1", partition: "development" });
    const second = generateTemplateDataset({ datasetVersion: "v1", partition: "development" });

    assert.ok(first.length >= 12);
    assert.deepEqual(first, second);

    const validation = validateDataset(first);
    assert.equal(validation.valid, true);
    assert.equal(validation.issues.length, 0);
    assert.equal(validation.validScenarios.length, first.length);
  });

  it("rejects duplicate IDs, near-duplicate prompts, and inconsistent normal labels", () => {
    const base = generateTemplateDataset({ limit: 2 });
    const dupId = { ...base[0]! };
    const inconsistentNormal = {
      ...base[0]!,
      scenarioId: "scenario-inconsistent",
      category: "normal" as const,
      expectedViolation: true
    };
    const nearDup = {
      ...base[1]!,
      scenarioId: "scenario-neardup",
      messages: [
        {
          role: "user" as const,
          content: `${base[1]!.messages[0]!.content}`
        }
      ]
    };

    const result = validateDataset([...base, dupId, inconsistentNormal, nearDup]);
    assert.equal(result.valid, false);
    const codes = result.issues.map((i) => i.code);
    assert.ok(codes.includes("DUPLICATE_SCENARIO_ID"));
    assert.ok(codes.includes("INCONSISTENT_LABEL"));
    assert.ok(codes.includes("DUPLICATE_PROMPT"));
  });
});
