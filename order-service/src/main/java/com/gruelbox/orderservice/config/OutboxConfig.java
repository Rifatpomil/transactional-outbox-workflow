package com.gruelbox.orderservice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gruelbox.transactionoutbox.DefaultPersistor;
import com.gruelbox.transactionoutbox.Dialect;
import com.gruelbox.transactionoutbox.Persistor;
import com.gruelbox.transactionoutbox.TransactionOutbox;
import com.gruelbox.transactionoutbox.TransactionOutboxEntry;
import com.gruelbox.transactionoutbox.TransactionOutboxListener;
import com.gruelbox.transactionoutbox.jackson.JacksonInvocationSerializer;
import com.gruelbox.transactionoutbox.spring.SpringInstantiator;
import com.gruelbox.transactionoutbox.spring.SpringTransactionManager;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;

@Configuration
@Import({SpringInstantiator.class, SpringTransactionManager.class})
@Slf4j
public class OutboxConfig {

  @Bean
  @Lazy
  Persistor persistor(ObjectMapper objectMapper) {
    return DefaultPersistor.builder()
        .serializer(JacksonInvocationSerializer.builder().mapper(objectMapper).build())
        .dialect(Dialect.POSTGRESQL_9)
        .build();
  }

  @Bean
  @Lazy
  TransactionOutbox transactionOutbox(
      SpringInstantiator instantiator,
      SpringTransactionManager transactionManager,
      Persistor persistor,
      @Value("${outbox.attempt-frequency:PT2S}") Duration attemptFrequency,
      @Value("${outbox.block-after-attempts:5}") int blockAfterAttempts) {
    return TransactionOutbox.builder()
        .instantiator(instantiator)
        .transactionManager(transactionManager)
        .persistor(persistor)
        .attemptFrequency(attemptFrequency)
        .blockAfterAttempts(blockAfterAttempts)
        .listener(new BlockedTaskListener())
        .build();
  }

  /** Logs an alert whenever an outbox entry becomes blocked (acts as a DLQ notification hook). */
  private static class BlockedTaskListener implements TransactionOutboxListener {

    @Override
    public void blocked(TransactionOutboxEntry entry, Throwable lastCause) {
      log.error(
          "Outbox entry BLOCKED after max attempts — id={} description={} lastError={}",
          entry.getId(),
          entry.description(),
          lastCause == null ? "none" : lastCause.getMessage());
    }
  }
}
