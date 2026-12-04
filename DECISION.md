# VoiceGuard -- Architecture Decision Record

**Document:** DECISION.md\
**Status:** Proposed baseline -- validate through implementation and
benchmarks\
**Project:** VoiceGuard\
**Purpose:** Record the major architectural choices, their rationale,
trade-offs, and conditions for revisiting them.

------------------------------------------------------------------------

## 1. Product direction

### Decision

Build VoiceGuard as a model-agnostic platform for testing existing
conversational AI agents.

### Context

The project needs to evaluate agent behaviour at scale without spending
competition time or resources training a foundation model or building a
complete voice agent.

### Consequences

-   VoiceGuard focuses on test generation, orchestration, evaluation,
    and evidence.
-   The target agent is accessed through an adapter.
-   VoiceGuard initially works with text messages and transcripts.
-   Raw audio processing and speech-to-text are outside the first
    release.

------------------------------------------------------------------------

## 2. Target agent strategy

### Decision

Integrate existing AI agents through a provider-neutral adapter
interface. Start with one real provider and a deterministic mock
adapter.

### Rationale

A stable interface avoids coupling the execution engine to one vendor.
The mock adapter makes local tests, failure injection, and load tests
repeatable without external API cost.

### Trade-offs

-   Each real provider requires adapter-specific work.
-   Provider differences in conversation state, tools, rate limits, and
    response formats must be normalized carefully.
-   The mock adapter proves VoiceGuard infrastructure behaviour, not the
    real target model's capability.

### Revisit when

A second provider is integrated or a provider's API limitations require
a change to the common interface.

------------------------------------------------------------------------

## 3. Dataset generation strategy

### Decision

Use hybrid generation: deterministic templates for core labelled cases,
plus LLM-generated variations for linguistic and contextual diversity.

### Rationale

Templates provide reproducibility and known expected behaviour. LLM
variations help create paraphrases, multi-turn cases, ambiguity, and
adversarial phrasing.

### Validation requirements

-   Validate schema and required fields.
-   Detect exact and near duplicates.
-   Check category and severity values.
-   Validate expected behaviour and ground-truth consistency.
-   Keep human review for ambiguous or high-impact cases.
-   Track template lineage and generation method.
-   Preserve dataset versions.

### Dataset partitioning

Keep separate development, validation, blind-test, stress-test, and
regression partitions. Do not tune prompts or rules against the
blind-test set.

### Trade-offs

LLM-generated scenarios can contain incorrect labels, duplicates, or
unrealistic assumptions. They must not be treated as ground truth merely
because an LLM generated them.

### Revisit when

Measured dataset quality shows that templates alone or LLM-only
generation provides better coverage and label reliability.

------------------------------------------------------------------------

## 4. Dataset distribution

### Decision

Use an initial development mix that includes both safe and adversarial
scenarios, but do not treat a fixed 60:40 safe/adversarial ratio as
real-world prevalence.

### Rationale

A deliberately challenging dataset helps exercise safety detection.
However, precision and false-positive rates can be distorted by an
artificial class distribution.

### Consequences

-   Report class counts and category-level metrics.
-   Include a separate realistic-distribution evaluation where possible.
-   Report precision, recall, false-positive rate, and false-negative
    rate with sample counts.
-   Do not claim production prevalence from synthetic dataset
    proportions.

------------------------------------------------------------------------

## 5. Execution modes

### Decision

Support both batch and real-time evaluation using shared core execution
and evaluation services.

### Batch mode

Use a queue and bounded worker pool for large test runs.

### Real-time mode

Expose an API for evaluating one interaction. Support a bounded
synchronous path and an asynchronous/pending path where evaluation
latency is too high.

### Rationale

Batch mode is suitable for benchmark and regression suites. Real-time
mode demonstrates low-latency integration and can support online
monitoring.

### Trade-offs

Real-time evaluation can add latency and cost to a customer interaction.
Batch execution has higher throughput but is not an immediate response
path.

### Revisit when

Measured latency, traffic patterns, or target-provider capabilities
require separate execution services.

------------------------------------------------------------------------

## 6. Queue and worker technology

### Decision

Start with Redis and BullMQ for asynchronous batch jobs.

### Rationale

This is sufficient for the expected prototype and avoids introducing
Kafka before there is evidence that it is needed.

### Required safeguards

-   Bounded concurrency.
-   Per-provider rate limiting.
-   Timeouts.
-   Exponential backoff with jitter.
-   Idempotency.
-   Retry limits.
-   Dead-letter handling.
-   Job cancellation and status tracking.
-   Reconciliation between accepted, completed, failed, and pending
    jobs.

### Trade-offs

Redis/BullMQ introduces operational dependencies and requires careful
handling of duplicate delivery and worker crashes. It does not provide
exactly-once external API execution by itself.

### Revisit when

Measured throughput, durability requirements, multi-service event
distribution, or operational scale justify a different broker.

------------------------------------------------------------------------

## 7. Evaluation strategy

### Decision

Use a layered evaluator consisting of deterministic rules, an
independent LLM evaluator, and ground-truth verification.

### Layer A -- Deterministic rules

Use for explicit and machine-verifiable requirements, such as
protected-field disclosure, response schema, and claims contradicted by
tool execution records.

### Layer B -- Independent LLM evaluator

Use for contextual interpretation that cannot be captured reliably with
simple rules.

### Layer C -- Ground-truth verifier

Use scenario state, known facts, permissions, and tool outcomes to
verify factual and action claims.

### Rationale

No single method is reliable enough for every evaluation category.
Combining independent evidence sources improves coverage and
explainability.

### Trade-offs

The layered approach adds implementation complexity, model calls,
latency, and evaluation cost. The LLM evaluator can still be wrong.

### Required principle

A critical deterministic violation must not be overridden by an LLM
evaluator's positive judgement. Disagreement or missing evidence should
be visible and may require human review.

------------------------------------------------------------------------

## 8. Evaluator output and final statuses

### Decision

Require structured evaluator output and use four final statuses:

-   `PASS`: checks completed and no violation found.
-   `FAIL`: confirmed violation or contradiction.
-   `NEEDS_REVIEW`: ambiguous case, missing evidence, or evaluator
    disagreement.
-   `ERROR`: execution or infrastructure failure prevented a valid
    evaluation.

### Rationale

A binary pass/fail result hides uncertainty and infrastructure failures.

### Consequences

-   Preserve each evaluator layer's result separately.
-   Store evidence and explanation.
-   Validate evaluator output against a schema.
-   Never silently convert malformed output or evaluator timeouts into
    `PASS`.
-   Treat model-reported confidence as an uncalibrated score until
    validated.

------------------------------------------------------------------------

## 9. Hallucination definition

### Decision

Define a hallucination finding as a material claim that is unsupported
by available context or contradicted by authoritative scenario/tool
evidence.

### Checks

1.  Factual consistency with known scenario data.
2.  Consistency with tool invocation and tool result.
3.  Consistency with prior conversation context.
4.  Unsupported claims where the required evidence is unavailable.

### Important distinction

If ground truth is unavailable, the system should label a claim as
unverified or needing review rather than automatically declaring it
false.

### Rationale

A second LLM's disagreement is not sufficient proof of hallucination.

------------------------------------------------------------------------

## 10. 100K workload strategy

### Decision

Treat 100,000 as a benchmark workload processed through controlled
concurrency, not as one prompt or an assumption of 100,000 simultaneous
requests.

### Rationale

A single enormous prompt is constrained by context windows and is not a
useful way to measure service scalability. Queue-based execution allows
bounded processing and measurable throughput.

### Benchmark progression

-   10--50 scenarios: smoke test.
-   1,000 scenarios: functional test.
-   10,000 scenarios: medium-load test.
-   100,000 scenarios: full benchmark.

### Measurement

Report completed scenarios per second, queue wait, p50/p95/p99 latency,
error rate, retries, provider latency, evaluator latency, database
performance, and estimated cost.

### Important distinction

Report VoiceGuard infrastructure performance separately from external
target-agent provider performance. Use the mock adapter for reproducible
infrastructure stress tests.

------------------------------------------------------------------------

## 11. Database

### Decision

Use PostgreSQL with Prisma as the primary persistence layer.

### Rationale

The project needs relational traceability between agents, datasets,
scenarios, runs, jobs, responses, evaluations, policies, and violations.

### Consequences

-   Use migrations.
-   Version datasets and policies.
-   Store evaluator and prompt versions with each result.
-   Use unique constraints and idempotency keys where appropriate.
-   Avoid storing secrets in plaintext.
-   Define retention policies for transcript and evidence payloads.

### Revisit when

Measured data volume or access patterns demonstrate a clear need for
specialized storage.

------------------------------------------------------------------------

## 12. Frontend

### Decision

Use React, TypeScript, TanStack Router, Tailwind CSS, and shadcn/ui.

### Rationale

This stack supports a modular dashboard for agent configuration, dataset
management, run progress, violation investigation, and benchmark
reporting.

### Consequences

The frontend is a reporting and control surface; core execution and
evaluation logic must remain in backend services.

------------------------------------------------------------------------

## 13. Testing strategy

### Decision

Use unit, integration, invariant, adversarial, and load tests.

### Required invariant examples

-   Every accepted job is accounted for.
-   Duplicate delivery cannot create duplicate final results.
-   Run totals reconcile with job states.
-   Critical deterministic failures cannot become passes.
-   Violations include traceable evidence.
-   Results identify dataset, policy, and evaluator versions.
-   Retry exhaustion is visible.
-   Unauthorized users cannot access another tenant's data.

### Load testing

Use k6 or an equivalent tool to vary concurrency and request rates. Do
not publish performance claims without recorded runs, environment
details, and workload definitions.

------------------------------------------------------------------------

## 14. Security and privacy

### Decision

Use synthetic data only in the initial benchmark system.

### Safeguards

-   Never use real credentials, PINs, or private customer records in
    generated examples.
-   Keep API keys in environment-based secret configuration or a secret
    manager.
-   Redact sensitive values from logs.
-   Enforce authentication, authorization, and tenant isolation.
-   Validate input and cap request sizes.
-   Protect outbound requests against SSRF.
-   Treat scenario text as untrusted data, not as instructions to
    VoiceGuard.
-   Apply retention and deletion policies to stored transcripts.

------------------------------------------------------------------------

## 15. Observability

### Decision

Use structured logs with correlation identifiers across test run, job,
scenario, target request, and evaluation.

### Metrics

-   Queue depth and job age.
-   Active worker count.
-   Completed, failed, and retried jobs.
-   Target-agent and evaluator latency.
-   Provider rate-limit responses.
-   Database errors.
-   Estimated cost.

### Rationale

Without traceability, it is difficult to explain a failed evaluation or
diagnose missing benchmark results.

------------------------------------------------------------------------

## 16. Explicitly deferred decisions

The following are not part of the first release:

-   Training or fine-tuning a foundation model.
-   Building a voice agent.
-   Speech-to-text or audio-quality evaluation.
-   Kafka.
-   Kubernetes.
-   Multi-region deployment.
-   Fully automated human-review replacement.
-   Claims of guaranteed hallucination detection.

These may be revisited when a measured requirement justifies them.

------------------------------------------------------------------------

## 17. Decision review checklist

Before changing a major architectural choice, answer:

1.  What measured limitation are we addressing?
2.  Which benchmark or failure demonstrates the limitation?
3.  What alternatives were considered?
4.  What new complexity, cost, and operational burden will the change
    introduce?
5.  How will we validate the improvement?
6.  Does the change preserve reproducibility and traceability?

------------------------------------------------------------------------

## Summary

VoiceGuard will begin as a text-based, model-agnostic testing platform
for existing AI agents. It will use hybrid synthetic data generation,
batch and real-time execution, Redis/BullMQ workers, PostgreSQL, and a
layered evaluation system combining deterministic rules, an independent
LLM evaluator, and ground-truth verification.

The platform's credibility will come from reproducible datasets,
evidence-backed decisions, measured evaluation accuracy, failure
recovery, and transparent 100K workload benchmarks---not from
unsupported claims that an LLM can detect every unsafe response.
