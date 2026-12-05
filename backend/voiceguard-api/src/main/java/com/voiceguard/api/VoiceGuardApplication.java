package com.voiceguard.api;

import com.voiceguard.api.cli.SmokeAndBenchmarkCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication(
    exclude = {
      DataSourceAutoConfiguration.class,
      HibernateJpaAutoConfiguration.class,
      JpaRepositoriesAutoConfiguration.class,
      FlywayAutoConfiguration.class,
      RedisAutoConfiguration.class,
      RedisRepositoriesAutoConfiguration.class
    })
@ConfigurationPropertiesScan
public class VoiceGuardApplication {

  public static void main(String[] args) throws Exception {
    for (String arg : args) {
      if ("--smoke".equals(arg)) {
        SmokeAndBenchmarkCli.runSmoke();
        return;
      }
      if ("--benchmark".equals(arg)) {
        SmokeAndBenchmarkCli.runBenchmark(args);
        return;
      }
    }
    SpringApplication.run(VoiceGuardApplication.class, args);
  }
}
