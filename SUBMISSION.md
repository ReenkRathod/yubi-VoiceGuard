**Submission Header:** Problem 4 – AI Voice Agent Safety & Invariant Verification  
**Candidate Name:** [Full Name]  
**Institution & Roll Identifier:** [College Name | Roll Number]  
**GitHub Repository Link:** https://github.com/ReenkRathod/yubi-VoiceGuard  
**Target Commit Hash:** [Update with final frozen SHA]

## 1. Problem Definition
VoiceGuard audits conversational AI agents against policy breaches, privacy leaks, credential solicitation, prompt injection, and tool-claim hallucinations up to 100,000-scenario scale. Because single LLM judges miss explicit constraints or agree with unsafe answers, VoiceGuard combines deterministic rules, ground-truth checks, and independent LLM evaluation under strict execution invariants.

## 2. Solution Approach with Use Case
1. Register a target agent (`mock` or SSRF-protected `http` adapter) and a versioned policy.
2. Generate and validate synthetic scenarios (`template`, `controlled_hybrid`, or LLM variations) across `development`, `validation`, `blind_test`, `stress_test`, and `regression` partitions.
3. Execute batch runs (inline thread pool or Redis worker pool) or bounded real-time evaluation (`/api/v1/evaluations/realtime`).
4. Inspect `PASS`, `FAIL`, `NEEDS_REVIEW`, or `ERROR` verdicts, traceable violation evidence, and exported regression suites.

**Trade-off:** VoiceGuard evaluates text transcripts first rather than raw audio/STT, isolating orchestration, safety precision, and scale invariants before adding speech adapters.

## 3. User Interface Design
`apps/web` provides a React 19, TypeScript, TanStack Router, and Tailwind CSS dashboard (`Overview`, `Agents & Policies`, `Datasets`, `Test Runs & Realtime`, `Violations`, `Benchmarks`) with tenant isolation (`x-tenant-id`), one-click compliant/unsafe demos, live prompt probing, and evidence inspection. Spring Boot serves the compiled SPA directly via `WebSpaFallbackController`.

## 4. System Architecture & Technical Approach
- **Backend Modules (Java 21 / Spring Boot 3.4.4):** `voiceguard-shared` (domain models/contracts), `voiceguard-dataset` (template lineage, Jaccard deduplication, cross-partition isolation), `voiceguard-rule-engine` (Layer A), `voiceguard-evaluator` (Layer B/C, aggregator, Precision/Recall/F1/p95 metrics), and `voiceguard-api` (REST `/api/v1`, PostgreSQL `JdbcTemplate` persistence, Jedis Redis worker queue, `--smoke`/`--benchmark` CLI).
- **Layered evaluation:**
  - *Layer A (Deterministic):* Negation-guarded checks for credential solicitation, SSN/card echoes, system leaks, verification bypasses, and `toolEvents` contradictions.
  - *Layer B (Independent LLM):* OpenAI/Gemini JSON evaluator framing transcripts as untrusted data; timeouts/malformed JSON map to `ERROR`/`NEEDS_REVIEW`.
  - *Layer C (Ground Truth):* Verifies balances, transaction states, and tool calls; missing ground truth maps to `unverified` (`NEEDS_REVIEW`).
  - *Aggregation:* Critical deterministic failures cannot be overridden by an LLM `PASS`.

## 5. Invariants, Concurrency & Edge Conditions
JUnit 5 suites (`InvariantsTest`, `GeneralizationAndLlmTest`, `FailureInjectionTest`, `VerticalSliceIntegrationTest`, `PostgresAndRedisIntegrationTest`) prove 10 invariants: terminal job accounting; idempotent finalization (`Evaluation.jobId` + `idempotencyKey`); linearizable `TestRun` count reconciliation via PostgreSQL `SELECT ... FOR UPDATE`; non-overridable critical rules; structured violation evidence; dataset/policy/evaluator/prompt version lineage; `DEAD_LETTER` + Redis DLQ on retry exhaustion; cancellation blocking new claims; tenant isolation; and safe handling of invalid/timed-out LLM outputs. Failure-injection tests cover 429 retries, timeouts, malformed JSON, SSRF private-IP blocking, and real-time `PENDING` fallback.

## 6. Empirical Benchmarks & Performance Metrics
Environment: Java `24.0.2`, `Windows 11 amd64`, 12 CPUs, `MockAgentAdapter` (`simulatedLatencyMs=0`, `concurrency=16`).

| Workload | Mode | Duration | Throughput | Target p50/p95/p99 | Processing p50/p95/p99 | Heap | Errors |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1,000 | memory/inline | 320 ms | 3,125.00 /s | 1 / 1 / 1 ms | 0 / 4 / 19 ms | 39 MB | 0 |
| 10,000 | memory/inline | 1,222 ms | 8,183.31 /s | 1 / 1 / 1 ms | 0 / 1 / 4 ms | 43 MB | 0 |
| 100,000 | memory/inline | 8,396 ms | 11,910.43 /s | 1 / 1 / 1 ms | 0 / 1 / 3 ms | 317 MB | 0 |
| 1,000 | postgres/redis | 46,072 ms | 21.71 /s | 1 / 1 / 1 ms | 7 / 17 / 59 ms | 34 MB | 0 |

## 7. Trade-Off Analysis & Scalability Limits
- **Trade-offs:** `InMemoryVoiceGuardRepository` + inline `FixedThreadPool` isolates orchestration overhead, whereas `JpaVoiceGuardRepository` + `RedisExecutionWorker` provides PostgreSQL/Redis crash durability at higher per-job transaction latency.
- **10x bottlenecks:** (1) Retaining 100K full payloads in memory uses 317 MB heap (~3.2 GB at 1M). (2) Durable Redis/Postgres throughput (21.71/s) is bounded by per-job `SELECT ... FOR UPDATE` row locking and single-job commits.
- **Remediation:** Stream transcripts to object storage, cache immutable scenarios per `runId` in worker memory/Redis, and batch `TestRun` counter updates.

## 8. AI Assistance Audit Log (Mandatory)
- **Tools used:** Gemini (agentic assistant) for Spring Boot backend completion (`JpaVoiceGuardRepository`, `RedisExecutionWorker`), JUnit 5 parity suites, multi-stage Dockerization, and benchmark automation.
- **Defects diagnosed & fixed:**
  1. *100K stdout logging bottleneck:* `ScenarioRunner` emitted 100,000 `INFO` log lines (~35 MB), slowing the 100K benchmark to `100,134 ms` (`998.66/s`). Switching per-job logs to `DEBUG` reduced 100K runtime to `8,396 ms` (`11,910.43/s`).
  2. *PostgreSQL lost-update race & Windows wrapper bug:* Fixed stale `ExecutionJob` totals via `SELECT ... FOR UPDATE` and stripped UTF-8 BOM + trailing-backslash quoting in `backend/mvnw.cmd`.
