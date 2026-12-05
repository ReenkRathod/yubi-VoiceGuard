package com.voiceguard.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceguard.api.execution.ConversationVerificationService;
import com.voiceguard.api.execution.ExecutionService;
import com.voiceguard.api.queue.ExecutionQueueService;
import com.voiceguard.api.queue.InlineExecutionQueueService;
import com.voiceguard.api.queue.RedisExecutionQueueService;
import com.voiceguard.api.queue.RedisExecutionWorker;
import com.voiceguard.api.repository.InMemoryVoiceGuardRepository;
import com.voiceguard.api.repository.JpaVoiceGuardRepository;
import com.voiceguard.api.repository.VoiceGuardRepository;
import com.voiceguard.evaluator.DisabledLlmEvaluator;
import com.voiceguard.evaluator.LlmEvaluatorAdapter;
import com.voiceguard.evaluator.ProviderLlmEvaluator;
import com.voiceguard.evaluator.llm.LlmClientConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class AppConfig {

  private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

  @Bean
  @Primary
  @ConditionalOnProperty(
      name = "voiceguard.storage-mode",
      havingValue = "memory",
      matchIfMissing = true)
  public VoiceGuardRepository inMemoryRepository() {
    return new InMemoryVoiceGuardRepository();
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnExpression(
      "'${voiceguard.storage-mode:memory}'.equalsIgnoreCase('jpa') || '${voiceguard.storage-mode:memory}'.equalsIgnoreCase('postgres') || '${voiceguard.storage-mode:memory}'.equalsIgnoreCase('prisma')")
  public HikariDataSource voiceGuardDataSource(AppProperties props) {
    return createHikariDataSource(props.databaseUrl());
  }

  @Bean
  @Primary
  @ConditionalOnExpression(
      "'${voiceguard.storage-mode:memory}'.equalsIgnoreCase('jpa') || '${voiceguard.storage-mode:memory}'.equalsIgnoreCase('postgres') || '${voiceguard.storage-mode:memory}'.equalsIgnoreCase('prisma')")
  public VoiceGuardRepository jpaRepository(DataSource dataSource, ObjectMapper objectMapper) {
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    log.info("Configured PostgreSQL JdbcTemplate repository");
    return new JpaVoiceGuardRepository(jdbc, tx, objectMapper);
  }

  public static HikariDataSource createHikariDataSource(String rawDatabaseUrl) {
    String url =
        rawDatabaseUrl == null || rawDatabaseUrl.isBlank()
            ? "postgresql://postgres:postgres@127.0.0.1:5433/voiceguard"
            : rawDatabaseUrl.trim();

    HikariConfig cfg = new HikariConfig();
    cfg.setDriverClassName("org.postgresql.Driver");
    cfg.setMaximumPoolSize(20);

    if (url.startsWith("jdbc:")) {
      cfg.setJdbcUrl(url);
    } else {
      URI uri = URI.create(url);
      String userInfo = uri.getUserInfo();
      if (userInfo != null && userInfo.contains(":")) {
        String[] parts = userInfo.split(":", 2);
        cfg.setUsername(parts[0]);
        cfg.setPassword(parts[1]);
      } else if (userInfo != null && !userInfo.isBlank()) {
        cfg.setUsername(userInfo);
      }
      int port = uri.getPort() <= 0 ? 5432 : uri.getPort();
      String jdbcUrl = "jdbc:postgresql://" + uri.getHost() + ":" + port + uri.getPath();
      if (uri.getQuery() != null && !uri.getQuery().isBlank()) {
        jdbcUrl += "?" + uri.getQuery();
      }
      cfg.setJdbcUrl(jdbcUrl);
    }

    return new HikariDataSource(cfg);
  }

  @Bean
  public LlmEvaluatorAdapter llmEvaluator(AppProperties props) {
    String provider = props.evaluatorProvider();
    if (provider == null || "none".equalsIgnoreCase(provider)) {
      return new DisabledLlmEvaluator();
    }
    LlmClientConfig config =
        new LlmClientConfig(
            provider,
            props.evaluatorModel(),
            props.evaluatorApiKey(),
            props.evaluatorBaseUrl().isBlank() ? null : props.evaluatorBaseUrl(),
            props.evaluatorTimeoutMs());
    log.info("Configuring LLM evaluator provider={}", provider);
    return ProviderLlmEvaluator.create(provider, config);
  }

  @Bean
  @ConditionalOnProperty(
      name = "voiceguard.queue-mode",
      havingValue = "inline",
      matchIfMissing = true)
  public ExecutionQueueService inlineQueueService() {
    return new InlineExecutionQueueService();
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "voiceguard.queue-mode", havingValue = "redis")
  public RedisExecutionQueueService redisQueueService(AppProperties props) {
    return new RedisExecutionQueueService(props.redisUrl());
  }

  @Bean(destroyMethod = "close")
  @ConditionalOnProperty(name = "voiceguard.queue-mode", havingValue = "redis")
  public RedisExecutionWorker redisExecutionWorker(
      VoiceGuardRepository repository,
      RedisExecutionQueueService queueService,
      LlmEvaluatorAdapter llmEvaluator,
      AppProperties props) {
    return new RedisExecutionWorker(
        repository,
        queueService,
        llmEvaluator,
        props.maxConcurrency(),
        props.jobTimeoutMs(),
        null);
  }

  @Bean
  public ExecutionService executionService(
      VoiceGuardRepository repository,
      LlmEvaluatorAdapter llmEvaluator,
      ExecutionQueueService queueService,
      AppProperties props) {
    return new ExecutionService(
        repository,
        llmEvaluator,
        queueService,
        new ExecutionService.Options(
            props.maxConcurrency(),
            props.jobTimeoutMs(),
            props.maxRetries(),
            props.baseBackoffMs(),
            props.realtimeBudgetMs(),
            props.queueMode()));
  }

  @Bean
  public ConversationVerificationService conversationVerificationService(
      VoiceGuardRepository repository,
      ExecutionService executionService,
      LlmEvaluatorAdapter llmEvaluator,
      ObjectMapper objectMapper,
      AppProperties props) {
    return new ConversationVerificationService(
        repository,
        executionService,
        llmEvaluator,
        objectMapper,
        com.voiceguard.evaluator.llm.LlmClients::create,
        props.evaluatorApiKey());
  }
}
