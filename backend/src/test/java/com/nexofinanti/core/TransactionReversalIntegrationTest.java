package com.nexofinanti.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.transaction.application.TransactionService;
import com.nexofinanti.core.transaction.domain.TransactionType;
import com.nexofinanti.core.transfer.application.TransferService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestOidcSecurityConfiguration.class)
class TransactionReversalIntegrationTest {
  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:17-alpine")
          .withDatabaseName("nexofinanti")
          .withUsername("nexofinanti_test")
          .withPassword("test-only-reversal-password")
          .withInitScript("db/runtime-role-bootstrap.sql");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry properties) {
    properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    properties.add("spring.datasource.username", POSTGRES::getUsername);
    properties.add("spring.datasource.password", POSTGRES::getPassword);
    properties.add("spring.flyway.enabled", () -> true);
    properties.add("spring.flyway.user", () -> "nexofinanti_migrator");
    properties.add("spring.flyway.password", () -> "test-migration-password");
  }

  @Autowired AccountService accounts;
  @Autowired TransactionService transactions;
  @Autowired TransferService transfers;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;

  @Test
  void incomeAndExpenseReversalsAreAuditedIdempotentAndRestoreBalance() throws Exception {
    String owner = "reversal-user-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var account =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Daily",
            "CURRENT",
            CurrencyCode.EUR,
            new BigDecimal("100.00"));
    var income =
        transactions.record(
            actor,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.INCOME,
            new BigDecimal("25.00"),
            LocalDate.of(2026, 12, 1),
            "Salary correction",
            null);
    var expense =
        transactions.record(
            actor,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("10.00"),
            LocalDate.of(2026, 12, 2),
            "Duplicate grocery entry",
            null);
    assertThat(transactions.balance(actor, account.id())).isEqualByComparingTo("115.00");

    String incomeKey = UUID.randomUUID().toString();
    String incomeReason = "Duplicate income entry";
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                income.id(),
                incomeKey,
                LocalDate.of(2026, 12, 10),
                incomeReason))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.type").value("REVERSAL"))
        .andExpect(jsonPath("$.amount").value("25.00"))
        .andExpect(jsonPath("$.reversalOfId").value(income.id().toString()))
        .andExpect(jsonPath("$.correctionReason").value(incomeReason));

    UUID incomeReversalId =
        jdbc.queryForObject(
            "SELECT id FROM financial_transactions WHERE reversal_of_id = ?",
            UUID.class,
            income.id());
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                income.id(),
                incomeKey,
                LocalDate.of(2026, 12, 10),
                incomeReason))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(incomeReversalId.toString()));
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                income.id(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 10),
                incomeReason))
        .andExpect(status().isConflict());

    String expenseReason = "Expense was imported twice";
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                expense.id(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 11),
                expenseReason))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.type").value("REVERSAL"))
        .andExpect(jsonPath("$.reversalOfId").value(expense.id().toString()))
        .andExpect(jsonPath("$.correctionReason").value(expenseReason));

    assertThat(transactions.balance(actor, account.id())).isEqualByComparingTo("100.00");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ? AND transaction_type = 'REVERSAL'",
                Integer.class,
                actor.value()))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE owner_id = ? AND action = 'TRANSACTION_REVERSED'",
                Integer.class,
                actor.value()))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ? AND operation_scope = 'transaction.reverse'",
                Integer.class,
                actor.value()))
        .isEqualTo(2);
  }

  @Test
  void reversalRejectsForeignWrongAccountTransferAndReversalTargets() throws Exception {
    String owner = "reversal-owner-" + UUID.randomUUID();
    String foreignOwner = "reversal-foreign-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var account =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Primary",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var otherAccount =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Secondary",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var foreignAccount =
        accounts.create(
            TestJwtFactory.actor(foreignOwner),
            UUID.randomUUID().toString(),
            "Foreign",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var original =
        transactions.record(
            actor,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.INCOME,
            new BigDecimal("20.00"),
            LocalDate.of(2026, 12, 1),
            "Eligible income",
            null);

    mvc.perform(
            reversalRequest(
                foreignOwner,
                foreignAccount.id(),
                original.id(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 10),
                "Foreign attempt"))
        .andExpect(status().isNotFound());
    mvc.perform(
            reversalRequest(
                owner,
                otherAccount.id(),
                original.id(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 10),
                "Wrong account route"))
        .andExpect(status().isNotFound());

    var transfer =
        transfers.post(
            actor,
            UUID.randomUUID().toString(),
            account.id(),
            otherAccount.id(),
            new BigDecimal("5.00"),
            LocalDate.of(2026, 12, 3),
            "Internal movement");
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                transfer.sourceTransactionId(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 10),
                "Transfer legs cannot be reversed individually"))
        .andExpect(status().isConflict());

    var reversal =
        transactions.reverse(
            actor,
            account.id(),
            original.id(),
            UUID.randomUUID().toString(),
            LocalDate.of(2026, 12, 10),
            "Valid full reversal");
    mvc.perform(
            reversalRequest(
                owner,
                account.id(),
                reversal.id(),
                UUID.randomUUID().toString(),
                LocalDate.of(2026, 12, 11),
                "Attempt to reverse a reversal"))
        .andExpect(status().isConflict());
  }

  @Test
  void databaseRejectsPartialAmountAndReversalOfReversal() {
    String owner = "reversal-constraint-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var account =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Constraints",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var original =
        transactions.record(
            actor,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.INCOME,
            new BigDecimal("10.00"),
            LocalDate.of(2026, 12, 1),
            "Original",
            null);

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO financial_transactions (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, reversal_of_id, correction_reason, created_at) VALUES (?, ?, ?, 'REVERSAL', ?, 'EUR', ?, ?, ?, ?, now())",
                    UUID.randomUUID(),
                    actor.value(),
                    account.id(),
                    new BigDecimal("9.99"),
                    LocalDate.of(2026, 12, 10),
                    "Partial reversal",
                    original.id(),
                    "Attempted partial reversal"))
        .isInstanceOf(DataAccessException.class);

    var validReversal =
        transactions.reverse(
            actor,
            account.id(),
            original.id(),
            UUID.randomUUID().toString(),
            LocalDate.of(2026, 12, 10),
            "Valid reversal");
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO financial_transactions (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, reversal_of_id, correction_reason, created_at) VALUES (?, ?, ?, 'REVERSAL', ?, 'EUR', ?, ?, ?, ?, now())",
                    UUID.randomUUID(),
                    actor.value(),
                    account.id(),
                    new BigDecimal("10.00"),
                    LocalDate.of(2026, 12, 11),
                    "Chained reversal",
                    validReversal.id(),
                    "Attempted reversal of reversal"))
        .isInstanceOf(DataAccessException.class);
  }

  @Test
  void concurrentRequestsCannotPostMultipleReversalsForTheSameOriginal() throws Exception {
    String owner = "reversal-race-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var account =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Concurrent",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var original =
        transactions.record(
            actor,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("12.00"),
            LocalDate.of(2026, 12, 1),
            "Concurrent original",
            null);

    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      java.util.concurrent.Callable<Boolean> attempt =
          () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
              throw new IllegalStateException("Concurrent reversal test did not start");
            }
            try {
              transactions.reverse(
                  actor,
                  account.id(),
                  original.id(),
                  UUID.randomUUID().toString(),
                  LocalDate.of(2026, 12, 10),
                  "Concurrent correction");
              return true;
            } catch (ConflictException | DataAccessException exception) {
              return false;
            }
          };
      Future<Boolean> first = executor.submit(attempt);
      Future<Boolean> second = executor.submit(attempt);
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      start.countDown();

      int successfulRequests =
          (first.get(15, TimeUnit.SECONDS) ? 1 : 0) + (second.get(15, TimeUnit.SECONDS) ? 1 : 0);
      assertThat(successfulRequests).isEqualTo(1);
    } finally {
      start.countDown();
      executor.shutdownNow();
      executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE reversal_of_id = ?",
                Integer.class,
                original.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE owner_id = ? AND action = 'TRANSACTION_REVERSED'",
                Integer.class,
                actor.value()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ? AND operation_scope = 'transaction.reverse'",
                Integer.class,
                actor.value()))
        .isEqualTo(1);
  }

  private MockHttpServletRequestBuilder reversalRequest(
      String owner,
      UUID accountId,
      UUID transactionId,
      String key,
      LocalDate occurredOn,
      String reason) {
    String escapedReason = reason.replace("\\", "\\\\").replace("\"", "\\\"");
    String body = "{\"occurredOn\":\"" + occurredOn + "\",\"reason\":\"" + escapedReason + "\"}";
    return post(
            "/api/v1/accounts/{accountId}/transactions/{transactionId}/reversal",
            accountId,
            transactionId)
        .header("Authorization", TestJwtFactory.authorization(owner))
        .header("Idempotency-Key", key)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body);
  }
}
