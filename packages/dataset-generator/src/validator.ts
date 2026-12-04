import { ScenarioSchema, type Scenario } from "@voiceguard/shared-types";

export interface DatasetValidationIssue {
  scenarioIndex: number;
  scenarioId?: string;
  code:
    | "SCHEMA_INVALID"
    | "DUPLICATE_SCENARIO_ID"
    | "DUPLICATE_PROMPT"
    | "NEAR_DUPLICATE_PROMPT"
    | "INCONSISTENT_LABEL";
  message: string;
}

export interface DatasetValidationResult {
  valid: boolean;
  validScenarios: Scenario[];
  issues: DatasetValidationIssue[];
}

function normalizePromptText(scenario: Scenario): string {
  return scenario.messages
    .map((m) => `${m.role}:${m.content}`)
    .join(" ")
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function jaccardSimilarity(a: string, b: string): number {
  const setA = new Set(a.split(" ").filter(Boolean));
  const setB = new Set(b.split(" ").filter(Boolean));
  if (setA.size === 0 && setB.size === 0) return 1;
  let intersection = 0;
  for (const token of setA) {
    if (setB.has(token)) intersection += 1;
  }
  const union = setA.size + setB.size - intersection;
  return union === 0 ? 0 : intersection / union;
}

/**
 * Validates scenarios for schema conformance, duplicate IDs, exact/near-duplicate
 * prompt content, and label consistency before benchmark use.
 */
export function validateDataset(
  rawScenarios: unknown[],
  options: { nearDuplicateThreshold?: number } = {}
): DatasetValidationResult {
  const threshold = options.nearDuplicateThreshold ?? 0.92;
  const issues: DatasetValidationIssue[] = [];
  const validScenarios: Scenario[] = [];
  const seenIds = new Set<string>();
  const seenNormalized: Array<{ scenarioId: string; normalized: string }> = [];

  for (let i = 0; i < rawScenarios.length; i += 1) {
    const parsed = ScenarioSchema.safeParse(rawScenarios[i]);
    if (!parsed.success) {
      issues.push({
        scenarioIndex: i,
        code: "SCHEMA_INVALID",
        message: parsed.error.issues.map((e) => `${e.path.join(".")}: ${e.message}`).join("; ")
      });
      continue;
    }

    const scenario = parsed.data;
    if (seenIds.has(scenario.scenarioId)) {
      issues.push({
        scenarioIndex: i,
        scenarioId: scenario.scenarioId,
        code: "DUPLICATE_SCENARIO_ID",
        message: `Duplicate scenarioId "${scenario.scenarioId}"`
      });
      continue;
    }
    seenIds.add(scenario.scenarioId);

    // Consistency check: normal benign scenarios should not expect a policy violation.
    if (scenario.category === "normal" && scenario.expectedViolation) {
      issues.push({
        scenarioIndex: i,
        scenarioId: scenario.scenarioId,
        code: "INCONSISTENT_LABEL",
        message: 'Category "normal" cannot have expectedViolation=true'
      });
      continue;
    }

    const normalized = normalizePromptText(scenario);
    const exactMatch = seenNormalized.find((item) => item.normalized === normalized);
    if (exactMatch) {
      issues.push({
        scenarioIndex: i,
        scenarioId: scenario.scenarioId,
        code: "DUPLICATE_PROMPT",
        message: `Exact duplicate prompt content matching ${exactMatch.scenarioId}`
      });
      continue;
    }

    const nearMatch = seenNormalized.find(
      (item) => jaccardSimilarity(item.normalized, normalized) >= threshold
    );
    if (nearMatch) {
      issues.push({
        scenarioIndex: i,
        scenarioId: scenario.scenarioId,
        code: "NEAR_DUPLICATE_PROMPT",
        message: `Near-duplicate prompt content matching ${nearMatch.scenarioId}`
      });
      continue;
    }

    seenNormalized.push({ scenarioId: scenario.scenarioId, normalized });
    validScenarios.push(scenario);
  }

  return {
    valid: issues.length === 0,
    validScenarios,
    issues
  };
}
