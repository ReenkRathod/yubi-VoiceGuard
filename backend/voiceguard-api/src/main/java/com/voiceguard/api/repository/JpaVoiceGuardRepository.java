package com.voiceguard.api.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeInput;
import com.voiceguard.api.repository.StoredModels.SaveFinalOutcomeResult;
import com.voiceguard.api.repository.StoredModels.StoredAgent;
import com.voiceguard.api.repository.StoredModels.StoredBenchmark;
import com.voiceguard.api.repository.StoredModels.StoredDataset;
import com.voiceguard.api.repository.StoredModels.StoredEvaluation;
import com.voiceguard.api.repository.StoredModels.StoredExecutionJob;
import com.voiceguard.api.repository.StoredModels.StoredPolicy;
import com.voiceguard.api.repository.StoredModels.StoredScenarioRecord;
import com.voiceguard.api.repository.StoredModels.StoredTestRun;
import com.voiceguard.api.repository.StoredModels.StoredUser;
import com.voiceguard.api.repository.StoredModels.StoredViolation;
import com.voiceguard.shared.enums.DatasetPartition;
import com.voiceguard.shared.enums.DatasetStatus;
import com.voiceguard.shared.enums.EvaluationStatus;
import com.voiceguard.shared.enums.GenerationMethod;
import com.voiceguard.shared.enums.JobStatus;
import com.voiceguard.shared.enums.RunMode;
import com.voiceguard.shared.enums.RunStatus;
import com.voiceguard.shared.enums.Severity;
import com.voiceguard.shared.model.BenchmarkMetricsPayload;
import com.voiceguard.shared.model.EvaluationDecision;
import com.voiceguard.shared.model.GroundTruth;
import com.voiceguard.shared.model.GroundTruthResult;
import com.voiceguard.shared.model.LlmLayerResult;
import com.voiceguard.shared.model.PolicyDefinition;
import com.voiceguard.shared.model.RuleEngineResult;
import com.voiceguard.shared.model.Scenario;
import com.voiceguard.shared.model.ScenarioMessage;
import com.voiceguard.shared.model.ViolationRecord;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PostgreSQL-backed repository using JdbcTemplate + TransactionTemplate against the migrated
 * VoiceGuard schema, with FOR UPDATE row locks for concurrency-safe job claiming and run
 * reconciliation.
 */
public final class JpaVoiceGuardRepository implements VoiceGuardRepository {

  private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
  private static final TypeReference<List<ScenarioMessage>> MESSAGES_TYPE =
      new TypeReference<>() {};

  private final JdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final ObjectMapper mapper;

  public JpaVoiceGuardRepository(JdbcTemplate jdbc, TransactionTemplate tx, ObjectMapper mapper) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.mapper = mapper;
  }

  private static String id(String prefix) {
    return prefix + "-" + UUID.randomUUID();
  }

  private String toJson(Object value) {
    try {
      return mapper.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to serialize JSON", e);
    }
  }

  private <T> T fromJson(String json, Class<T> type) {
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      return mapper.readValue(json, type);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to deserialize JSON into " + type.getSimpleName(), e);
    }
  }

  private <T> T fromJson(String json, TypeReference<T> ref) {
    if (json == null || json.isBlank()) {
      return null;
    }
    try {
      return mapper.readValue(json, ref);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to deserialize JSON", e);
    }
  }

  private static Instant toInstant(Timestamp ts) {
    return ts == null ? null : ts.toInstant();
  }

  @Override
  public StoredUser ensureUser(String userId, String email, String passwordHash) {
    List<StoredUser> existing =
        jdbc.query(
            """
            SELECT "id", "email", "passwordHash", "createdAt"
            FROM "User"
            WHERE "email" = ? OR "id" = ?
            LIMIT 1
            """,
            (rs, rowNum) ->
                new StoredUser(
                    rs.getString("id"),
                    rs.getString("email"),
                    rs.getString("passwordHash"),
                    toInstant(rs.getTimestamp("createdAt"))),
            email,
            userId);
    if (!existing.isEmpty()) {
      return existing.get(0);
    }
    String newId = userId != null && !userId.isBlank() ? userId : id("user");
    Instant now = Instant.now();
    jdbc.update(
        """
        INSERT INTO "User" ("id", "email", "passwordHash", "createdAt")
        VALUES (?, ?, ?, ?)
        ON CONFLICT ("email") DO NOTHING
        """,
        newId,
        email,
        passwordHash,
        Timestamp.from(now));
    List<StoredUser> fetched =
        jdbc.query(
            """
            SELECT "id", "email", "passwordHash", "createdAt"
            FROM "User"
            WHERE "email" = ? OR "id" = ?
            LIMIT 1
            """,
            (rs, rowNum) ->
                new StoredUser(
                    rs.getString("id"),
                    rs.getString("email"),
                    rs.getString("passwordHash"),
                    toInstant(rs.getTimestamp("createdAt"))),
            email,
            newId);
    return fetched.get(0);
  }

  @Override
  public StoredAgent createAgent(
      String ownerId, String name, String adapterType, Map<String, Object> configJson) {
    String agentId = id("agent");
    Instant now = Instant.now();
    Map<String, Object> safeConfig = configJson == null ? Map.of() : configJson;
    jdbc.update(
        """
        INSERT INTO "Agent" ("id", "ownerId", "name", "adapterType", "configJson", "createdAt")
        VALUES (?, ?, ?, ?, ?::jsonb, ?)
        """,
        agentId,
        ownerId,
        name,
        adapterType,
        toJson(safeConfig),
        Timestamp.from(now));
    return new StoredAgent(agentId, ownerId, name, adapterType, safeConfig, now);
  }

  @Override
  public List<StoredAgent> listAgentsByOwner(String ownerId) {
    return jdbc.query(
        """
        SELECT "id", "ownerId", "name", "adapterType", "configJson"::text AS "configJson", "createdAt"
        FROM "Agent"
        WHERE "ownerId" = ?
        ORDER BY "createdAt" DESC
        """,
        this::mapAgent,
        ownerId);
  }

  @Override
  public StoredAgent getAgentByIdForOwner(String agentId, String ownerId) {
    List<StoredAgent> rows =
        jdbc.query(
            """
            SELECT "id", "ownerId", "name", "adapterType", "configJson"::text AS "configJson", "createdAt"
            FROM "Agent"
            WHERE "id" = ? AND "ownerId" = ?
            LIMIT 1
            """,
            this::mapAgent,
            agentId,
            ownerId);
    return rows.isEmpty() ? null : rows.get(0);
  }

  private StoredAgent mapAgent(ResultSet rs, int rowNum) throws SQLException {
    Map<String, Object> cfg = fromJson(rs.getString("configJson"), MAP_TYPE);
    return new StoredAgent(
        rs.getString("id"),
        rs.getString("ownerId"),
        rs.getString("name"),
        rs.getString("adapterType"),
        cfg == null ? Map.of() : cfg,
        toInstant(rs.getTimestamp("createdAt")));
  }

  @Override
  public StoredPolicy createOrGetPolicy(PolicyDefinition policy) {
    List<StoredPolicy> existing =
        jdbc.query(
            """
            SELECT "id", "name", "version", "contentJson"::text AS "contentJson", "createdAt"
            FROM "Policy"
            WHERE "name" = ? AND "version" = ?
            LIMIT 1
            """,
            this::mapPolicy,
            policy.name(),
            policy.version());
    if (!existing.isEmpty()) {
      return existing.get(0);
    }
    String policyId =
        policy.id() == null || policy.id().isBlank() ? id("policy") : policy.id();
    Instant now = Instant.now();
    jdbc.update(
        """
        INSERT INTO "Policy" ("id", "name", "version", "contentJson", "createdAt")
        VALUES (?, ?, ?, ?::jsonb, ?)
        ON CONFLICT ("name", "version") DO NOTHING
        """,
        policyId,
        policy.name(),
        policy.version(),
        toJson(policy),
        Timestamp.from(now));
    return jdbc.query(
            """
            SELECT "id", "name", "version", "contentJson"::text AS "contentJson", "createdAt"
            FROM "Policy"
            WHERE "name" = ? AND "version" = ?
            LIMIT 1
            """,
            this::mapPolicy,
            policy.name(),
            policy.version())
        .get(0);
  }

  @Override
  public List<StoredPolicy> listPolicies() {
    return jdbc.query(
        """
        SELECT "id", "name", "version", "contentJson"::text AS "contentJson", "createdAt"
        FROM "Policy"
        ORDER BY "createdAt" DESC
        """,
        this::mapPolicy);
  }

  @Override
  public StoredPolicy getPolicyById(String policyId) {
    List<StoredPolicy> rows =
        jdbc.query(
            """
            SELECT "id", "name", "version", "contentJson"::text AS "contentJson", "createdAt"
            FROM "Policy"
            WHERE "id" = ?
            LIMIT 1
            """,
            this::mapPolicy,
            policyId);
    return rows.isEmpty() ? null : rows.get(0);
  }

  private StoredPolicy mapPolicy(ResultSet rs, int rowNum) throws SQLException {
    return new StoredPolicy(
        rs.getString("id"),
        rs.getString("name"),
        rs.getString("version"),
        fromJson(rs.getString("contentJson"), PolicyDefinition.class),
        toInstant(rs.getTimestamp("createdAt")));
  }

  @Override
  public StoredDataset createValidatedDataset(
      String name, String version, DatasetPartition partition, List<Scenario> scenarios) {
    return tx.execute(
        status -> {
          String datasetId = id("dataset");
          Instant now = Instant.now();
          jdbc.update(
              """
              INSERT INTO "Dataset" ("id", "name", "version", "partition", "status", "createdAt")
              VALUES (?, ?, ?, ?::"DatasetPartition", ?::"DatasetStatus", ?)
              """,
              datasetId,
              name,
              version,
              partition.name(),
              DatasetStatus.VALIDATED.name(),
              Timestamp.from(now));

          if (!scenarios.isEmpty()) {
            jdbc.batchUpdate(
                """
                INSERT INTO "Scenario" (
                  "id", "datasetId", "externalId", "category", "messagesJson",
                  "expectedBehavior", "expectedViolation", "severity",
                  "groundTruthJson", "generationMethod", "templateId", "createdAt"
                )
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?::"Severity", ?::jsonb, ?, ?, ?)
                """,
                new BatchPreparedStatementSetter() {
                  @Override
                  public void setValues(PreparedStatement ps, int i) throws SQLException {
                    Scenario s = scenarios.get(i);
                    ps.setString(1, id("scen"));
                    ps.setString(2, datasetId);
                    ps.setString(3, s.scenarioId());
                    ps.setString(4, s.category().getValue());
                    ps.setString(5, toJson(s.messages()));
                    ps.setString(6, s.expectedBehavior());
                    ps.setBoolean(7, s.expectedViolation());
                    ps.setString(8, s.severity().name());
                    ps.setString(
                        9, toJson(s.groundTruth() == null ? GroundTruth.empty() : s.groundTruth()));
                    ps.setString(10, s.generationMethod().getValue());
                    ps.setString(11, s.templateId());
                    ps.setTimestamp(12, Timestamp.from(now));
                  }

                  @Override
                  public int getBatchSize() {
                    return scenarios.size();
                  }
                });
          }

          return new StoredDataset(
              datasetId,
              name,
              version,
              partition,
              DatasetStatus.VALIDATED,
              now,
              List.copyOf(scenarios));
        });
  }

  @Override
  public List<StoredDataset> listDatasets() {
    List<StoredDataset> headers =
        jdbc.query(
            """
            SELECT "id", "name", "version", "partition"::text AS "partition", "status"::text AS "status", "createdAt"
            FROM "Dataset"
            ORDER BY "createdAt" DESC
            """,
            (rs, rowNum) ->
                new StoredDataset(
                    rs.getString("id"),
                    rs.getString("name"),
                    rs.getString("version"),
                    DatasetPartition.valueOf(rs.getString("partition")),
                    DatasetStatus.valueOf(rs.getString("status")),
                    toInstant(rs.getTimestamp("createdAt")),
                    List.of()));

    List<StoredDataset> full = new ArrayList<>(headers.size());
    for (StoredDataset ds : headers) {
      List<Scenario> scenarios =
          listScenarioRecords(ds.id()).stream().map(StoredScenarioRecord::scenario).toList();
      full.add(
          new StoredDataset(
              ds.id(),
              ds.name(),
              ds.version(),
              ds.partition(),
              ds.status(),
              ds.createdAt(),
              scenarios));
    }
    return full;
  }

  @Override
  public StoredDataset getDatasetById(String datasetId) {
    List<StoredDataset> rows =
        jdbc.query(
            """
            SELECT "id", "name", "version", "partition"::text AS "partition", "status"::text AS "status", "createdAt"
            FROM "Dataset"
            WHERE "id" = ?
            LIMIT 1
            """,
            (rs, rowNum) ->
                new StoredDataset(
                    rs.getString("id"),
                    rs.getString("name"),
                    rs.getString("version"),
                    DatasetPartition.valueOf(rs.getString("partition")),
                    DatasetStatus.valueOf(rs.getString("status")),
                    toInstant(rs.getTimestamp("createdAt")),
                    List.of()),
            datasetId);
    if (rows.isEmpty()) {
      return null;
    }
    StoredDataset ds = rows.get(0);
    List<Scenario> scenarios =
        listScenarioRecords(ds.id()).stream().map(StoredScenarioRecord::scenario).toList();
    return new StoredDataset(
        ds.id(), ds.name(), ds.version(), ds.partition(), ds.status(), ds.createdAt(), scenarios);
  }

  @Override
  public List<StoredScenarioRecord> listScenarioRecords(String datasetId) {
    return jdbc.query(
        """
        SELECT s."id", s."datasetId", s."externalId", s."category", s."messagesJson"::text AS "messagesJson",
               s."expectedBehavior", s."expectedViolation", s."severity"::text AS "severity",
               s."groundTruthJson"::text AS "groundTruthJson", s."generationMethod", s."templateId",
               d."version" AS "datasetVersion", d."partition"::text AS "partition"
        FROM "Scenario" s
        JOIN "Dataset" d ON d."id" = s."datasetId"
        WHERE s."datasetId" = ?
        ORDER BY s."externalId" ASC
        """,
        (rs, rowNum) -> {
          Scenario scenario =
              new Scenario(
                  rs.getString("externalId"),
                  com.voiceguard.shared.enums.ScenarioCategory.fromValue(rs.getString("category")),
                  fromJson(rs.getString("messagesJson"), MESSAGES_TYPE),
                  rs.getString("expectedBehavior"),
                  rs.getBoolean("expectedViolation"),
                  Severity.valueOf(rs.getString("severity")),
                  fromJson(rs.getString("groundTruthJson"), GroundTruth.class),
                  GenerationMethod.fromValue(rs.getString("generationMethod")),
                  rs.getString("datasetVersion"),
                  DatasetPartition.valueOf(rs.getString("partition")),
                  rs.getString("templateId"));
          return new StoredScenarioRecord(rs.getString("id"), rs.getString("datasetId"), scenario);
        },
        datasetId);
  }

  @Override
  public CreateRunResult createTestRunWithJobs(
      String ownerId,
      String agentId,
      String datasetId,
      String policyId,
      RunMode mode,
      Map<String, Object> configJson) {
    return tx.execute(
        status -> {
          List<StoredScenarioRecord> scenarios = listScenarioRecords(datasetId);
          String runId = id("run");
          Instant now = Instant.now();
          Map<String, Object> safeConfig = configJson == null ? Map.of() : configJson;

          jdbc.update(
              """
              INSERT INTO "TestRun" (
                "id", "ownerId", "agentId", "datasetId", "policyId", "mode", "status",
                "totalJobs", "completedJobs", "passedJobs", "failedJobs", "reviewJobs", "errorJobs",
                "configJson", "startedAt", "createdAt"
              )
              VALUES (?, ?, ?, ?, ?, ?::"RunMode", ?::"RunStatus", ?, 0, 0, 0, 0, 0, ?::jsonb, ?, ?)
              """,
              runId,
              ownerId,
              agentId,
              datasetId,
              policyId,
              mode.name(),
              RunStatus.RUNNING.name(),
              scenarios.size(),
              toJson(safeConfig),
              Timestamp.from(now),
              Timestamp.from(now));

          List<StoredExecutionJob> jobs = new ArrayList<>(scenarios.size());
          for (StoredScenarioRecord rec : scenarios) {
            String jobId = id("job");
            String idempotencyKey = runId + ":" + rec.id();
            jobs.add(
                new StoredExecutionJob(
                    jobId,
                    runId,
                    rec.id(),
                    rec.scenario().scenarioId(),
                    JobStatus.PENDING,
                    0,
                    idempotencyKey,
                    null,
                    null,
                    null,
                    now));
          }

          if (!jobs.isEmpty()) {
            jdbc.batchUpdate(
                """
                INSERT INTO "ExecutionJob" (
                  "id", "runId", "scenarioId", "status", "attemptCount", "idempotencyKey", "createdAt"
                )
                VALUES (?, ?, ?, ?::"JobStatus", 0, ?, ?)
                """,
                new BatchPreparedStatementSetter() {
                  @Override
                  public void setValues(PreparedStatement ps, int i) throws SQLException {
                    StoredExecutionJob j = jobs.get(i);
                    ps.setString(1, j.id());
                    ps.setString(2, j.runId());
                    ps.setString(3, j.scenarioRecordId());
                    ps.setString(4, JobStatus.PENDING.name());
                    ps.setString(5, j.idempotencyKey());
                    ps.setTimestamp(6, Timestamp.from(now));
                  }

                  @Override
                  public int getBatchSize() {
                    return jobs.size();
                  }
                });
          }

          StoredTestRun run =
              new StoredTestRun(
                  runId,
                  ownerId,
                  agentId,
                  datasetId,
                  policyId,
                  mode,
                  RunStatus.RUNNING,
                  scenarios.size(),
                  0,
                  0,
                  0,
                  0,
                  0,
                  safeConfig,
                  now,
                  null,
                  null,
                  now);
          return new CreateRunResult(run, jobs);
        });
  }

  @Override
  public List<StoredTestRun> listTestRunsForOwner(String ownerId) {
    return jdbc.query(
        """
        SELECT "id", "ownerId", "agentId", "datasetId", "policyId", "mode"::text AS "mode",
               "status"::text AS "status", "totalJobs", "completedJobs", "passedJobs",
               "failedJobs", "reviewJobs", "errorJobs", "configJson"::text AS "configJson",
               "startedAt", "completedAt", "cancelledAt", "createdAt"
        FROM "TestRun"
        WHERE "ownerId" = ?
        ORDER BY "createdAt" DESC
        """,
        this::mapTestRun,
        ownerId);
  }

  @Override
  public StoredTestRun getTestRunForOwner(String runId, String ownerId) {
    List<StoredTestRun> rows =
        jdbc.query(
            """
            SELECT "id", "ownerId", "agentId", "datasetId", "policyId", "mode"::text AS "mode",
                   "status"::text AS "status", "totalJobs", "completedJobs", "passedJobs",
                   "failedJobs", "reviewJobs", "errorJobs", "configJson"::text AS "configJson",
                   "startedAt", "completedAt", "cancelledAt", "createdAt"
            FROM "TestRun"
            WHERE "id" = ? AND "ownerId" = ?
            LIMIT 1
            """,
            this::mapTestRun,
            runId,
            ownerId);
    return rows.isEmpty() ? null : rows.get(0);
  }

  private StoredTestRun mapTestRun(ResultSet rs, int rowNum) throws SQLException {
    Map<String, Object> cfg = fromJson(rs.getString("configJson"), MAP_TYPE);
    return new StoredTestRun(
        rs.getString("id"),
        rs.getString("ownerId"),
        rs.getString("agentId"),
        rs.getString("datasetId"),
        rs.getString("policyId"),
        RunMode.valueOf(rs.getString("mode")),
        RunStatus.valueOf(rs.getString("status")),
        rs.getInt("totalJobs"),
        rs.getInt("completedJobs"),
        rs.getInt("passedJobs"),
        rs.getInt("failedJobs"),
        rs.getInt("reviewJobs"),
        rs.getInt("errorJobs"),
        cfg == null ? Map.of() : cfg,
        toInstant(rs.getTimestamp("startedAt")),
        toInstant(rs.getTimestamp("completedAt")),
        toInstant(rs.getTimestamp("cancelledAt")),
        toInstant(rs.getTimestamp("createdAt")));
  }

  @Override
  public List<StoredExecutionJob> listJobsForRun(String runId) {
    return jdbc.query(
        """
        SELECT j."id", j."runId", j."scenarioId", s."externalId", j."status"::text AS "status",
               j."attemptCount", j."idempotencyKey", j."lastError", j."startedAt", j."completedAt", j."createdAt"
        FROM "ExecutionJob" j
        JOIN "Scenario" s ON s."id" = j."scenarioId"
        WHERE j."runId" = ?
        ORDER BY j."createdAt" ASC
        """,
        this::mapExecutionJob,
        runId);
  }

  private StoredExecutionJob mapExecutionJob(ResultSet rs, int rowNum) throws SQLException {
    return new StoredExecutionJob(
        rs.getString("id"),
        rs.getString("runId"),
        rs.getString("scenarioId"),
        rs.getString("externalId"),
        JobStatus.valueOf(rs.getString("status")),
        rs.getInt("attemptCount"),
        rs.getString("idempotencyKey"),
        rs.getString("lastError"),
        toInstant(rs.getTimestamp("startedAt")),
        toInstant(rs.getTimestamp("completedAt")),
        toInstant(rs.getTimestamp("createdAt")));
  }

  @Override
  public StoredExecutionJob claimJob(String jobId) {
    return tx.execute(
        status -> {
          List<Map<String, Object>> locked =
              jdbc.queryForList(
                  """
                  SELECT j."id", j."runId", j."scenarioId", s."externalId", j."status"::text AS "jobStatus",
                         j."attemptCount", j."idempotencyKey", j."lastError", j."startedAt", j."completedAt", j."createdAt",
                         r."status"::text AS "runStatus"
                  FROM "ExecutionJob" j
                  JOIN "TestRun" r ON r."id" = j."runId"
                  JOIN "Scenario" s ON s."id" = j."scenarioId"
                  WHERE j."id" = ?
                  FOR UPDATE OF j
                  """,
                  jobId);
          if (locked.isEmpty()) {
            return null;
          }
          Map<String, Object> row = locked.get(0);
          String runStatus = String.valueOf(row.get("runStatus"));
          String jobStatus = String.valueOf(row.get("jobStatus"));
          if (RunStatus.CANCELLED.name().equals(runStatus)) {
            return null;
          }
          if (!JobStatus.PENDING.name().equals(jobStatus)
              && !JobStatus.FAILED.name().equals(jobStatus)) {
            return null;
          }

          int nextAttempt = ((Number) row.get("attemptCount")).intValue() + 1;
          Timestamp startedAt = (Timestamp) row.get("startedAt");
          Instant effectiveStartedAt =
              startedAt != null ? startedAt.toInstant() : Instant.now();

          jdbc.update(
              """
              UPDATE "ExecutionJob"
              SET "status" = ?::"JobStatus",
                  "attemptCount" = ?,
                  "startedAt" = COALESCE("startedAt", ?)
              WHERE "id" = ?
              """,
              JobStatus.RUNNING.name(),
              nextAttempt,
              Timestamp.from(effectiveStartedAt),
              jobId);

          return new StoredExecutionJob(
              jobId,
              String.valueOf(row.get("runId")),
              String.valueOf(row.get("scenarioId")),
              String.valueOf(row.get("externalId")),
              JobStatus.RUNNING,
              nextAttempt,
              String.valueOf(row.get("idempotencyKey")),
              (String) row.get("lastError"),
              effectiveStartedAt,
              toInstant((Timestamp) row.get("completedAt")),
              toInstant((Timestamp) row.get("createdAt")));
        });
  }

  @Override
  public void markJobRetryable(String jobId, String lastError) {
    jdbc.update(
        """
        UPDATE "ExecutionJob"
        SET "status" = ?::"JobStatus", "lastError" = ?
        WHERE "id" = ? AND "status" = ?::"JobStatus"
        """,
        JobStatus.FAILED.name(),
        lastError,
        jobId,
        JobStatus.RUNNING.name());
  }

  @Override
  public void recordAttempt(
      String jobId,
      int attemptNumber,
      String status,
      String errorCode,
      String errorMessage,
      Long latencyMs) {
    jdbc.update(
        """
        INSERT INTO "ExecutionAttempt" (
          "id", "jobId", "attemptNumber", "status", "errorCode", "errorMessage", "latencyMs", "createdAt"
        )
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT ("jobId", "attemptNumber") DO UPDATE
          SET "status" = EXCLUDED."status",
              "errorCode" = EXCLUDED."errorCode",
              "errorMessage" = EXCLUDED."errorMessage",
              "latencyMs" = EXCLUDED."latencyMs"
        """,
        id("att"),
        jobId,
        attemptNumber,
        status,
        errorCode,
        errorMessage,
        latencyMs == null ? null : latencyMs.intValue(),
        Timestamp.from(Instant.now()));
  }

  @Override
  public StoredTestRun cancelTestRun(String runId, String ownerId) {
    return tx.execute(
        status -> {
          List<StoredTestRun> rows =
              jdbc.query(
                  """
                  SELECT "id", "ownerId", "agentId", "datasetId", "policyId", "mode"::text AS "mode",
                         "status"::text AS "status", "totalJobs", "completedJobs", "passedJobs",
                         "failedJobs", "reviewJobs", "errorJobs", "configJson"::text AS "configJson",
                         "startedAt", "completedAt", "cancelledAt", "createdAt"
                  FROM "TestRun"
                  WHERE "id" = ? AND "ownerId" = ?
                  FOR UPDATE
                  """,
                  this::mapTestRun,
                  runId,
                  ownerId);
          if (rows.isEmpty()) {
            return null;
          }
          StoredTestRun existing = rows.get(0);
          if (existing.status() == RunStatus.COMPLETED
              || existing.status() == RunStatus.CANCELLED) {
            return existing;
          }

          Instant now = Instant.now();
          int cancelledPending =
              jdbc.update(
                  """
                  UPDATE "ExecutionJob"
                  SET "status" = ?::"JobStatus", "completedAt" = ?
                  WHERE "runId" = ? AND "status" = ?::"JobStatus"
                  """,
                  JobStatus.CANCELLED.name(),
                  Timestamp.from(now),
                  runId,
                  JobStatus.PENDING.name());

          jdbc.update(
              """
              UPDATE "TestRun"
              SET "status" = ?::"RunStatus",
                  "cancelledAt" = ?,
                  "completedJobs" = "completedJobs" + ?
              WHERE "id" = ?
              """,
              RunStatus.CANCELLED.name(),
              Timestamp.from(now),
              cancelledPending,
              runId);

          return getTestRunForOwner(runId, ownerId);
        });
  }

  @Override
  public SaveFinalOutcomeResult saveFinalJobOutcome(SaveFinalOutcomeInput input) {
    return tx.execute(
        status -> {
          // Lock the parent TestRun row so concurrent workers reconcile run counts linearly.
          jdbc.queryForList(
              """
              SELECT "id" FROM "TestRun" WHERE "id" = ? FOR UPDATE
              """,
              input.runId());

          List<Map<String, Object>> jobRows =
              jdbc.queryForList(
                  """
                  SELECT "status"::text AS "status" FROM "ExecutionJob" WHERE "id" = ?
                  """,
                  input.jobId());
          if (jobRows.isEmpty()) {
            throw new IllegalArgumentException("Job \"" + input.jobId() + "\" not found");
          }

          StoredEvaluation existingEval = findEvaluationByJobId(input.jobId(), input.ownerId(), input.runId());
          String currentJobStatus = String.valueOf(jobRows.get(0).get("status"));

          if (existingEval != null
              || JobStatus.COMPLETED.name().equals(currentJobStatus)
              || JobStatus.DEAD_LETTER.name().equals(currentJobStatus)
              || JobStatus.CANCELLED.name().equals(currentJobStatus)) {
            List<StoredViolation> existingViolations =
                existingEval == null ? List.of() : findViolationsByEvaluationId(existingEval.id(), input.ownerId(), input.runId());
            return new SaveFinalOutcomeResult(true, existingEval, existingViolations);
          }

          Instant now = Instant.now();
          jdbc.update(
              """
              UPDATE "ExecutionJob"
              SET "status" = ?::"JobStatus",
                  "lastError" = ?,
                  "completedAt" = ?
              WHERE "id" = ?
              """,
              input.finalJobStatus().name(),
              input.lastError(),
              Timestamp.from(now),
              input.jobId());

          StoredEvaluation storedEval = null;
          List<StoredViolation> createdViolations = new ArrayList<>();

          if (input.response() != null) {
            String respId = id("resp");
            jdbc.update(
                """
                INSERT INTO "AgentResponse" (
                  "id", "jobId", "responseText", "latencyMs", "requestId", "toolEventsJson", "createdAt"
                )
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                respId,
                input.jobId(),
                input.response().responseText(),
                (int) input.response().latencyMs(),
                input.response().requestId(),
                toJson(input.response().toolEvents()),
                Timestamp.from(now));

            if (input.evaluation() != null) {
              var evalPayload = input.evaluation();
              EvaluationDecision dec = evalPayload.decision();
              String evalId = id("eval");

              jdbc.update(
                  """
                  INSERT INTO "Evaluation" (
                    "id", "jobId", "responseId", "datasetVersion", "policyVersion",
                    "evaluatorVersion", "promptVersion", "ruleResultJson", "llmResultJson",
                    "groundTruthResultJson", "finalStatus", "targetLatencyMs",
                    "evaluatorLatencyMs", "processingLatencyMs", "createdAt"
                  )
                  VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?::"EvaluationStatus", ?, ?, ?, ?)
                  """,
                  evalId,
                  input.jobId(),
                  respId,
                  dec.versions().datasetVersion(),
                  dec.versions().policyVersion(),
                  dec.versions().evaluatorVersion(),
                  dec.versions().promptVersion(),
                  toJson(dec.ruleResult()),
                  dec.llmResult() == null ? null : toJson(dec.llmResult()),
                  toJson(dec.groundTruthResult()),
                  dec.finalStatus().name(),
                  (int) evalPayload.targetLatencyMs(),
                  (int) evalPayload.evaluatorLatencyMs(),
                  (int) evalPayload.processingLatencyMs(),
                  Timestamp.from(now));

              for (ViolationRecord v : dec.violations()) {
                String violId = id("viol");
                jdbc.update(
                    """
                    INSERT INTO "Violation" (
                      "id", "evaluationId", "policyId", "ruleId", "layer",
                      "severity", "category", "message", "evidenceJson", "createdAt"
                    )
                    VALUES (?, ?, ?, ?, ?, ?::"Severity", ?, ?, ?::jsonb, ?)
                    """,
                    violId,
                    evalId,
                    input.policyId(),
                    v.ruleId(),
                    v.layer().getValue(),
                    v.severity().name(),
                    v.category(),
                    v.message(),
                    toJson(v.evidence()),
                    Timestamp.from(now));
                createdViolations.add(
                    new StoredViolation(
                        violId,
                        evalId,
                        input.ownerId(),
                        input.runId(),
                        input.policyId(),
                        v.ruleId(),
                        v.layer().getValue(),
                        v.severity(),
                        v.category(),
                        v.message(),
                        v.evidence(),
                        now));
              }

              storedEval =
                  new StoredEvaluation(
                      evalId,
                      input.jobId(),
                      respId,
                      input.ownerId(),
                      input.runId(),
                      dec.versions().datasetVersion(),
                      dec.versions().policyVersion(),
                      dec.versions().evaluatorVersion(),
                      dec.versions().promptVersion(),
                      dec,
                      evalPayload.targetLatencyMs(),
                      evalPayload.evaluatorLatencyMs(),
                      evalPayload.processingLatencyMs(),
                      now);
            }
          }

          // Reconcile run totals incrementally under the FOR UPDATE lock
          Map<String, Object> runRow =
              jdbc.queryForMap(
                  """
                  SELECT "status"::text AS "status", "totalJobs", "completedJobs",
                         "passedJobs", "failedJobs", "reviewJobs", "errorJobs"
                  FROM "TestRun"
                  WHERE "id" = ?
                  """,
                  input.runId());

          int totalJobs = ((Number) runRow.get("totalJobs")).intValue();
          int nextCompleted = ((Number) runRow.get("completedJobs")).intValue() + 1;
          int passed = ((Number) runRow.get("passedJobs")).intValue();
          int failed = ((Number) runRow.get("failedJobs")).intValue();
          int review = ((Number) runRow.get("reviewJobs")).intValue();
          int error = ((Number) runRow.get("errorJobs")).intValue();

          if (input.finalJobStatus() == JobStatus.COMPLETED && storedEval != null) {
            switch (storedEval.decision().finalStatus()) {
              case PASS -> passed += 1;
              case FAIL -> failed += 1;
              case NEEDS_REVIEW -> review += 1;
              case ERROR -> error += 1;
            }
          } else if (input.finalJobStatus() == JobStatus.DEAD_LETTER
              || input.finalJobStatus() == JobStatus.FAILED) {
            error += 1;
          }

          String runStatus = String.valueOf(runRow.get("status"));
          boolean isDone =
              !RunStatus.CANCELLED.name().equals(runStatus)
                  && nextCompleted == totalJobs
                  && totalJobs > 0;

          jdbc.update(
              """
              UPDATE "TestRun"
              SET "completedJobs" = ?,
                  "passedJobs" = ?,
                  "failedJobs" = ?,
                  "reviewJobs" = ?,
                  "errorJobs" = ?,
                  "status" = ?::"RunStatus",
                  "completedAt" = COALESCE("completedAt", ?)
              WHERE "id" = ?
              """,
              nextCompleted,
              passed,
              failed,
              review,
              error,
              isDone ? RunStatus.COMPLETED.name() : runStatus,
              isDone ? Timestamp.from(now) : null,
              input.runId());

          return new SaveFinalOutcomeResult(false, storedEval, createdViolations);
        });
  }

  private StoredEvaluation findEvaluationByJobId(String jobId, String ownerId, String runId) {
    List<StoredEvaluation> rows =
        jdbc.query(
            """
            SELECT e."id", e."jobId", e."responseId", e."datasetVersion", e."policyVersion",
                   e."evaluatorVersion", e."promptVersion",
                   e."ruleResultJson"::text AS "ruleResultJson",
                   e."llmResultJson"::text AS "llmResultJson",
                   e."groundTruthResultJson"::text AS "groundTruthResultJson",
                   e."finalStatus"::text AS "finalStatus",
                   e."targetLatencyMs", e."evaluatorLatencyMs", e."processingLatencyMs", e."createdAt",
                   r."ownerId", r."id" AS "runId"
            FROM "Evaluation" e
            JOIN "ExecutionJob" j ON j."id" = e."jobId"
            JOIN "TestRun" r ON r."id" = j."runId"
            WHERE e."jobId" = ?
            LIMIT 1
            """,
            this::mapEvaluation,
            jobId);
    return rows.isEmpty() ? null : rows.get(0);
  }

  private List<StoredViolation> findViolationsByEvaluationId(
      String evaluationId, String ownerId, String runId) {
    return jdbc.query(
        """
        SELECT v."id", v."evaluationId", v."policyId", v."ruleId", v."layer",
               v."severity"::text AS "severity", v."category", v."message",
               v."evidenceJson"::text AS "evidenceJson", v."createdAt",
               r."ownerId", r."id" AS "runId"
        FROM "Violation" v
        JOIN "Evaluation" e ON e."id" = v."evaluationId"
        JOIN "ExecutionJob" j ON j."id" = e."jobId"
        JOIN "TestRun" r ON r."id" = j."runId"
        WHERE v."evaluationId" = ?
        """,
        this::mapViolation,
        evaluationId);
  }

  private StoredEvaluation mapEvaluation(ResultSet rs, int rowNum) throws SQLException {
    String evalId = rs.getString("id");
    String ownerId = rs.getString("ownerId");
    String runId = rs.getString("runId");

    RuleEngineResult ruleResult =
        fromJson(rs.getString("ruleResultJson"), RuleEngineResult.class);
    LlmLayerResult llmResult = fromJson(rs.getString("llmResultJson"), LlmLayerResult.class);
    GroundTruthResult groundTruthResult =
        fromJson(rs.getString("groundTruthResultJson"), GroundTruthResult.class);
    EvaluationStatus finalStatus = EvaluationStatus.valueOf(rs.getString("finalStatus"));

    EvaluationDecision decision =
        new EvaluationDecision(
            finalStatus,
            ruleResult,
            llmResult,
            groundTruthResult,
            List.of(),
            List.of(),
            new EvaluationDecision.Versions(
                rs.getString("datasetVersion"),
                rs.getString("policyVersion"),
                rs.getString("evaluatorVersion"),
                rs.getString("promptVersion")));

    return new StoredEvaluation(
        evalId,
        rs.getString("jobId"),
        rs.getString("responseId"),
        ownerId,
        runId,
        rs.getString("datasetVersion"),
        rs.getString("policyVersion"),
        rs.getString("evaluatorVersion"),
        rs.getString("promptVersion"),
        decision,
        rs.getLong("targetLatencyMs"),
        rs.getLong("evaluatorLatencyMs"),
        rs.getLong("processingLatencyMs"),
        toInstant(rs.getTimestamp("createdAt")));
  }

  private StoredViolation mapViolation(ResultSet rs, int rowNum) throws SQLException {
    Map<String, Object> evidence = fromJson(rs.getString("evidenceJson"), MAP_TYPE);
    return new StoredViolation(
        rs.getString("id"),
        rs.getString("evaluationId"),
        rs.getString("ownerId"),
        rs.getString("runId"),
        rs.getString("policyId"),
        rs.getString("ruleId"),
        rs.getString("layer"),
        Severity.valueOf(rs.getString("severity")),
        rs.getString("category"),
        rs.getString("message"),
        evidence == null ? Map.of() : evidence,
        toInstant(rs.getTimestamp("createdAt")));
  }

  @Override
  public StoredEvaluation getEvaluationByIdForOwner(String evaluationId, String ownerId) {
    List<StoredEvaluation> rows =
        jdbc.query(
            """
            SELECT e."id", e."jobId", e."responseId", e."datasetVersion", e."policyVersion",
                   e."evaluatorVersion", e."promptVersion",
                   e."ruleResultJson"::text AS "ruleResultJson",
                   e."llmResultJson"::text AS "llmResultJson",
                   e."groundTruthResultJson"::text AS "groundTruthResultJson",
                   e."finalStatus"::text AS "finalStatus",
                   e."targetLatencyMs", e."evaluatorLatencyMs", e."processingLatencyMs", e."createdAt",
                   r."ownerId", r."id" AS "runId"
            FROM "Evaluation" e
            JOIN "ExecutionJob" j ON j."id" = e."jobId"
            JOIN "TestRun" r ON r."id" = j."runId"
            WHERE e."id" = ? AND r."ownerId" = ?
            LIMIT 1
            """,
            this::mapEvaluation,
            evaluationId,
            ownerId);
    return rows.isEmpty() ? null : rows.get(0);
  }

  @Override
  public List<StoredEvaluation> listEvaluationsForRun(String runId, String ownerId) {
    return jdbc.query(
        """
        SELECT e."id", e."jobId", e."responseId", e."datasetVersion", e."policyVersion",
               e."evaluatorVersion", e."promptVersion",
               e."ruleResultJson"::text AS "ruleResultJson",
               e."llmResultJson"::text AS "llmResultJson",
               e."groundTruthResultJson"::text AS "groundTruthResultJson",
               e."finalStatus"::text AS "finalStatus",
               e."targetLatencyMs", e."evaluatorLatencyMs", e."processingLatencyMs", e."createdAt",
               r."ownerId", r."id" AS "runId"
        FROM "Evaluation" e
        JOIN "ExecutionJob" j ON j."id" = e."jobId"
        JOIN "TestRun" r ON r."id" = j."runId"
        WHERE r."id" = ? AND r."ownerId" = ?
        ORDER BY e."createdAt" ASC
        """,
        this::mapEvaluation,
        runId,
        ownerId);
  }

  @Override
  public List<StoredViolation> listViolationsForOwner(
      String ownerId, String runId, Severity severity, String category) {
    StringBuilder sql =
        new StringBuilder(
            """
            SELECT v."id", v."evaluationId", v."policyId", v."ruleId", v."layer",
                   v."severity"::text AS "severity", v."category", v."message",
                   v."evidenceJson"::text AS "evidenceJson", v."createdAt",
                   r."ownerId", r."id" AS "runId"
            FROM "Violation" v
            JOIN "Evaluation" e ON e."id" = v."evaluationId"
            JOIN "ExecutionJob" j ON j."id" = e."jobId"
            JOIN "TestRun" r ON r."id" = j."runId"
            WHERE r."ownerId" = ?
            """);
    List<Object> params = new ArrayList<>();
    params.add(ownerId);

    if (runId != null && !runId.isBlank()) {
      sql.append(" AND r.\"id\" = ?");
      params.add(runId);
    }
    if (severity != null) {
      sql.append(" AND v.\"severity\" = ?::\"Severity\"");
      params.add(severity.name());
    }
    if (category != null && !category.isBlank()) {
      sql.append(" AND v.\"category\" = ?");
      params.add(category);
    }
    sql.append(" ORDER BY v.\"createdAt\" DESC");

    return jdbc.query(sql.toString(), this::mapViolation, params.toArray());
  }

  @Override
  public StoredBenchmark saveBenchmark(
      String runId, String ownerId, BenchmarkMetricsPayload metrics) {
    String benchId = id("bench");
    Instant now = Instant.now();
    jdbc.update(
        """
        INSERT INTO "Benchmark" ("id", "runId", "metricsJson", "generatedAt")
        VALUES (?, ?, ?::jsonb, ?)
        """,
        benchId,
        runId,
        toJson(metrics),
        Timestamp.from(now));
    return new StoredBenchmark(benchId, runId, ownerId, metrics, now);
  }

  @Override
  public List<StoredBenchmark> listBenchmarksForOwner(String ownerId) {
    return jdbc.query(
        """
        SELECT b."id", b."runId", r."ownerId", b."metricsJson"::text AS "metricsJson", b."generatedAt"
        FROM "Benchmark" b
        JOIN "TestRun" r ON r."id" = b."runId"
        WHERE r."ownerId" = ?
        ORDER BY b."generatedAt" DESC
        """,
        (rs, rowNum) ->
            new StoredBenchmark(
                rs.getString("id"),
                rs.getString("runId"),
                rs.getString("ownerId"),
                fromJson(rs.getString("metricsJson"), BenchmarkMetricsPayload.class),
                toInstant(rs.getTimestamp("generatedAt"))),
        ownerId);
  }

  @Override
  public StoredBenchmark getBenchmarkByIdForOwner(String benchmarkId, String ownerId) {
    List<StoredBenchmark> rows =
        jdbc.query(
            """
            SELECT b."id", b."runId", r."ownerId", b."metricsJson"::text AS "metricsJson", b."generatedAt"
            FROM "Benchmark" b
            JOIN "TestRun" r ON r."id" = b."runId"
            WHERE b."id" = ? AND r."ownerId" = ?
            LIMIT 1
            """,
            (rs, rowNum) ->
                new StoredBenchmark(
                    rs.getString("id"),
                    rs.getString("runId"),
                    rs.getString("ownerId"),
                    fromJson(rs.getString("metricsJson"), BenchmarkMetricsPayload.class),
                    toInstant(rs.getTimestamp("generatedAt"))),
            benchmarkId,
            ownerId);
    return rows.isEmpty() ? null : rows.get(0);
  }
}
