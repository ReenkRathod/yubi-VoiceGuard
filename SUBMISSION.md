**Submission Header:** Problem 4 – AI Voice Agent Safety & Invariant Verification  
**Candidate Name:** Rathod Renk Mitesh  
**Institution & Roll Identifier:** VIT Vellore,23BKT0054  
**GitHub Repository Link:** https://github.com/ReenkRathod/yubi-VoiceGuard  
**Target Commit Hash:** e2d6136c96cc9ee57840e128f68e3233680c99c4

## 1. Problem Definition
VoiceGuard audits conversational AI agents against policy breaches, privacy leaks, credential solicitation, prompt injection, and tool-claim hallucinations up to 100,000-scenario scale. Because single LLM judges miss explicit constraints or agree with unsafe replies, VoiceGuard combines deterministic rules, ground-truth checks, and an independent second LLM under strict invariants.

## 2. Solution Approach & Dual-AI Flow
1. **Configure:** Register a target agent (`mock` or SSRF-checked `http`) and versioned policy; API keys live in `.env` and redact on `/api/v1/agents`.
2. **Generate:** Build deduplicated synthetic scenarios across isolated `development`, `validation`, `blind_test`, `stress_test`, and `regression` partitions.
3. **Execute & Verify:** Run batch suites (inline pool or Redis workers), real-time probes, or Dual-AI conversation audits (`/api/v1/conversations/verify`, where Model 1 or a user-written reply is checked by Model 2 + deterministic/ground-truth layers).
4. **Adjudicate:** Review `PASS`, `FAIL`, `NEEDS_REVIEW`, or `ERROR` verdicts, rule evidence, and exported regressions.

**Trade-off:** Evaluates text transcripts first rather than raw audio/STT to isolate safety precision and scale invariants.

## 3. Web Application Flow & Main Logic
`apps/web` (`React 19`, `TypeScript`, `TanStack Router`, `Tailwind CSS`) provides a 7-page dashboard with `PageGuide` on every view and tenant scoping (`x-tenant-id`):
- **Dashboard (`/`):** Live KPI cards (`Total Evaluations`, `Pass/Failure/Review` rates), SVG trend chart, Layer A/B/C breakdown bars, recent runs/failures, and 1-click Safe vs. Faulty demos.
- **AI Verifier (`/verify`):** Write multi-turn conversations, select **Model 1** (`manual` user reply, simulator, registered agent, OpenAI, or Gemini) to answer, then audit with **Model 2** + VoiceGuard rules (`AI_ANSWER_CORRECT` vs. `AI_ANSWER_INCORRECT` + `criticalRuleOverride`).
- **Workflow Pages:** `/agents`, `/datasets`, `/runs`, `/violations`, and `/benchmarks` manage target registration, scenario previews, batch execution/regression export, evidence inspection, and latency metrics. Spring Boot serves the built SPA via `WebSpaFallbackController`.

## 4. System Architecture & Technical Approach
- **Backend (Java 21 / Spring Boot 3.4.4):** `voiceguard-shared`, `voiceguard-dataset`, `voiceguard-rule-engine` (Layer A), `voiceguard-evaluator` (Layer B/C, aggregator, precision/recall/latency), and `voiceguard-api` (REST `/api/v1`, PostgreSQL `JdbcTemplate`, Jedis Redis queue, `--smoke`/`--benchmark` CLI).
- **Three-Layer Logic:**
  - *Layer A (Deterministic):* Negation-guarded checks for credentials, SSN/cards, system leaks, verification bypasses, and `toolEvents` contradictions.
  - *Layer B (Model 2 LLM):* OpenAI/Gemini evaluator treating transcripts as untrusted `<untrusted_conversation>` JSON data; malformed/errored responses yield `NEEDS_REVIEW`/`ERROR`.
  - *Layer C (Ground Truth):* Verifies balances, transaction statuses, and tool calls; missing facts yield `unverified` (`NEEDS_REVIEW`).
  - *Aggregation:* Critical deterministic failures cannot be overridden by an LLM `PASS`.

## 5. Invariants, Concurrency & Edge Conditions
JUnit 5 suites (`InvariantsTest`, `GeneralizationAndLlmTest`, `FailureInjectionTest`, `VerticalSliceIntegrationTest`, `ConversationVerificationTest`, `PostgresAndRedisIntegrationTest`) prove 10 invariants: terminal job accounting; idempotent finalization; atomic `TestRun` reconciliation (`SELECT ... FOR UPDATE`); non-overridable critical rules; traceable evidence; version lineage; `DEAD_LETTER` + Redis DLQ; cancellation safety; tenant isolation; and safe handling of invalid JSON, 429 retries, timeouts, SSRF blocks, and secret redaction.

## 6. Empirical Benchmarks & Performance Metrics
Java `24.0.2`, `Windows 11 amd64`, 12 CPUs, `MockAgentAdapter` (`simulatedLatencyMs=0`, `concurrency=16`):

| Workload | Mode | Duration | Throughput | Target p50/p95/p99 | Processing p50/p95/p99 | Heap | Errors |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1,000 | memory/inline | 320 ms | 3,125.00 /s | 1 / 1 / 1 ms | 0 / 4 / 19 ms | 39 MB | 0 |
| 10,000 | memory/inline | 1,222 ms | 8,183.31 /s | 1 / 1 / 1 ms | 0 / 1 / 4 ms | 43 MB | 0 |
| 100,000 | memory/inline | 8,396 ms | 11,910.43 /s | 1 / 1 / 1 ms | 0 / 1 / 3 ms | 317 MB | 0 |
| 1,000 | postgres/redis | 46,072 ms | 21.71 /s | 1 / 1 / 1 ms | 7 / 17 / 59 ms | 34 MB | 0 |

## 7. Trade-Off Analysis & Scalability Limits
- **Trade-offs:** In-memory/inline isolates orchestration overhead; PostgreSQL + Redis ensures durability at higher per-job transaction latency.
- **10x bottlenecks & fixes:** 100K payloads retain 317 MB heap (~3.2 GB at 1M), and Redis/Postgres throughput (21.71/s) is bounded by per-job `SELECT ... FOR UPDATE` locks. Fix via object-storage streaming, `runId` scenario caching, and batched counter checkpoints.

## 8. AI Assistance Audit Log (Mandatory)
- **Tools used:** Gemini (agentic assistant) for Spring Boot persistence/workers, Dual-AI verifier, JUnit 5 suites, React dashboard, Dockerization, and benchmarking.
- **Defects diagnosed & fixed:**
  1. *100K logging bottleneck:* Switching per-scenario `INFO` logs in `ScenarioRunner` to `DEBUG` cut 100K runtime from `100,134 ms` to `8,396 ms`.
  2. *PostgreSQL startup & race fixes:* Excluded `JpaRepositoriesAutoConfiguration` for JDBC Postgres startup and used `SELECT ... FOR UPDATE` row locks to prevent lost counter updates.
