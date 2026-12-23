package com.nexofinanti.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.shared.api.ConflictException;
import com.nexofinanti.core.transaction.application.CategoryService;
import com.nexofinanti.core.transaction.application.TransactionService;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import com.nexofinanti.core.transaction.domain.TransactionType;
import com.nexofinanti.core.transfer.application.TransferService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestOidcSecurityConfiguration.class)
class FinancialCoreIntegrationTest {
  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:17-alpine")
          .withDatabaseName("nexofinanti")
          .withUsername("nexofinanti_test")
          .withPassword("test-only-password")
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
  @Autowired CategoryService categories;
  @Autowired TransactionService transactions;
  @Autowired TransferService transfers;
  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired PlatformTransactionManager transactionManager;

  @Test
  void migrationCreatesFinancialSchemaAndConstraints() {
    Integer version =
        jdbc.queryForObject(
            "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank DESC LIMIT 1",
            Integer.class);
    assertThat(version).isEqualTo(7);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '5' AND success = true",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'financial_transfers'",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(DISTINCT trigger_name) FROM information_schema.triggers WHERE trigger_name = 'financial_transactions_immutable'",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void auditEventsAreAppendOnlyAtTheDatabaseBoundary() {
    UUID eventId = UUID.randomUUID();
    String ownerId = "audit-append-only-" + UUID.randomUUID();
    UUID resourceId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO audit_events (id, owner_id, action, resource_type, resource_id, occurred_at) VALUES (?, ?, ?, ?, ?, now())",
        eventId,
        ownerId,
        "TEST_EVENT",
        "TEST_RESOURCE",
        resourceId);

    var original =
        jdbc.queryForMap(
            "SELECT owner_id, action, resource_type, resource_id FROM audit_events WHERE id = ?",
            eventId);
    assertThat(original).containsEntry("owner_id", ownerId).containsEntry("action", "TEST_EVENT");

    assertThatThrownBy(
            () -> jdbc.update("UPDATE audit_events SET action = 'CHANGED' WHERE id = ?", eventId))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("audit_events are append-only: UPDATE is not permitted");
    assertAuditEventUnchanged(eventId, original);

    assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_events WHERE id = ?", eventId))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("audit_events are append-only: DELETE is not permitted");
    assertAuditEventUnchanged(eventId, original);

    assertThatThrownBy(() -> jdbc.execute("TRUNCATE TABLE audit_events"))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("audit_events are append-only: TRUNCATE is not permitted");
    assertAuditEventUnchanged(eventId, original);
  }

  private void assertAuditEventUnchanged(UUID eventId, java.util.Map<String, Object> original) {
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE id = ?", Integer.class, eventId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForMap(
                "SELECT owner_id, action, resource_type, resource_id FROM audit_events WHERE id = ?",
                eventId))
        .containsAllEntriesOf(original);
  }

  @Test
  void databaseRejectsNonFiniteAndExcessPrecisionAmounts() {
    String owner = "finite-value-user-" + UUID.randomUUID();
    for (String value : new String[] {"Infinity", "-Infinity", "NaN", "1.001"}) {
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      """
                    INSERT INTO financial_accounts (id, owner_id, name, account_type, currency, opening_balance, created_at)
                    VALUES (?, ?, 'Invalid', 'CURRENT', 'EUR', ?::numeric, now())
                    """,
                      UUID.randomUUID(),
                      owner,
                      value))
          .isInstanceOf(DataIntegrityViolationException.class);
    }

    UUID accountId =
        accounts
            .create(
                new ActorId(owner),
                UUID.randomUUID().toString(),
                "Finite",
                "CURRENT",
                CurrencyCode.EUR,
                BigDecimal.ZERO)
            .id();
    for (String value : new String[] {"Infinity", "NaN", "1.001"}) {
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      """
                    INSERT INTO financial_transactions
                        (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, created_at)
                    VALUES (?, ?, ?, 'INCOME', ?::numeric, 'EUR', current_date, 'Invalid amount', now())
                    """,
                      UUID.randomUUID(),
                      owner,
                      accountId,
                      value))
          .isInstanceOf(DataIntegrityViolationException.class);
    }
  }

  @Test
  void balanceIsDerivedAndWritesAreIdempotentAndAudited() {
    ActorId owner = new ActorId("integration-user-" + UUID.randomUUID());
    var incomeCategory =
        categories.create(owner, UUID.randomUUID().toString(), "Salary", TransactionType.INCOME);
    var expenseCategory =
        categories.create(owner, UUID.randomUUID().toString(), "Food", TransactionType.EXPENSE);
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Daily",
            "CURRENT",
            CurrencyCode.EUR,
            new BigDecimal("100.00"));

    var first =
        transactions.record(
            owner,
            account.id(),
            "income-key-" + UUID.randomUUID(),
            TransactionType.INCOME,
            new BigDecimal("25.50"),
            LocalDate.of(2026, 12, 1),
            "Salary",
            incomeCategory.id());
    var expenseKey = "expense-key-" + UUID.randomUUID();
    var expense =
        transactions.record(
            owner,
            account.id(),
            expenseKey,
            TransactionType.EXPENSE,
            new BigDecimal("7.25"),
            LocalDate.of(2026, 12, 2),
            "Groceries",
            expenseCategory.id());
    var replay =
        transactions.record(
            owner,
            account.id(),
            expenseKey,
            TransactionType.EXPENSE,
            new BigDecimal("7.25"),
            LocalDate.of(2026, 12, 2),
            "Groceries",
            expenseCategory.id());

    assertThat(replay.id()).isEqualTo(expense.id());
    assertThat(transactions.balance(owner, account.id())).isEqualByComparingTo("118.25");
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ?",
                Integer.class,
                owner.value()))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE owner_id = ? AND action = 'TRANSACTION_POSTED'",
                Integer.class,
                owner.value()))
        .isEqualTo(2);
    assertThat(first.id()).isNotEqualTo(expense.id());
  }

  @Test
  void reusingAnIdempotencyKeyWithDifferentRequestConflictsWithoutPartialWrite() {
    ActorId owner = new ActorId("idempotency-user-" + UUID.randomUUID());
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Daily",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    String key = "reused-key-" + UUID.randomUUID();
    transactions.record(
        owner,
        account.id(),
        key,
        TransactionType.EXPENSE,
        new BigDecimal("5.00"),
        LocalDate.of(2026, 12, 1),
        "First request",
        null);

    assertThatThrownBy(
            () ->
                transactions.record(
                    owner,
                    account.id(),
                    key,
                    TransactionType.EXPENSE,
                    new BigDecimal("6.00"),
                    LocalDate.of(2026, 12, 1),
                    "Different request",
                    null))
        .isInstanceOf(ConflictException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ?",
                Integer.class,
                owner.value()))
        .isEqualTo(1);
    assertThat(transactions.balance(owner, account.id())).isEqualByComparingTo("-5.00");
  }

  @Test
  void transactionAndIdempotencyClaimRollBackWhenAuditWriteFails() {
    String ownerValue = "atomicity-user-" + UUID.randomUUID();
    ActorId owner = new ActorId(ownerValue);
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Atomicity",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    String key = "audit-failure-" + UUID.randomUUID();
    String constraint = "reject_test_transaction_audit";
    jdbc.execute(
        "ALTER TABLE audit_events ADD CONSTRAINT "
            + constraint
            + " CHECK (action <> 'TRANSACTION_POSTED' OR owner_id <> '"
            + ownerValue
            + "')");
    try {
      assertThatThrownBy(
              () ->
                  transactions.record(
                      owner,
                      account.id(),
                      key,
                      TransactionType.INCOME,
                      new BigDecimal("12.34"),
                      LocalDate.of(2026, 12, 1),
                      "Atomicity check",
                      null))
          .isInstanceOf(DataAccessException.class);

      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ?",
                  Integer.class,
                  ownerValue))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ? AND operation_scope = 'transaction.create' AND idempotency_key = ?",
                  Integer.class,
                  ownerValue,
                  key))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT COUNT(*) FROM audit_events WHERE owner_id = ? AND action = 'TRANSACTION_POSTED'",
                  Integer.class,
                  ownerValue))
          .isZero();
      assertThat(transactions.balance(owner, account.id())).isEqualByComparingTo(BigDecimal.ZERO);
    } finally {
      jdbc.execute("ALTER TABLE audit_events DROP CONSTRAINT " + constraint);
    }
  }

  @Test
  void postedFinancialTransactionCannotBeUpdatedOrDeleted() {
    ActorId owner = new ActorId("immutable-user-" + UUID.randomUUID());
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Immutable",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var posted =
        transactions.record(
            owner,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("19.95"),
            LocalDate.of(2026, 12, 10),
            "Original expense",
            null);
    var original =
        jdbc.queryForMap(
            "SELECT transaction_type, amount, description FROM financial_transactions WHERE id = ?",
            posted.id());

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE financial_transactions SET description = 'Changed' WHERE id = ?",
                    posted.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM financial_transactions WHERE id = ?", posted.id()))
        .isInstanceOf(DataAccessException.class);

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE id = ?",
                Integer.class,
                posted.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForMap(
                "SELECT transaction_type, amount, description FROM financial_transactions WHERE id = ?",
                posted.id()))
        .containsAllEntriesOf(original);
  }

  @Test
  void ledgerTruncationIsRejectedWithoutChangingTransactionsTransfersBalancesOrHistory() {
    ActorId owner = new ActorId("ledger-truncate-user-" + UUID.randomUUID());
    var source =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Source",
            "CURRENT",
            CurrencyCode.EUR,
            new BigDecimal("100.00"));
    var destination =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Destination",
            "SAVINGS",
            CurrencyCode.EUR,
            new BigDecimal("20.00"));
    var expense =
        transactions.record(
            owner,
            source.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("4.00"),
            LocalDate.of(2026, 12, 9),
            "Before transfer",
            null);
    var transfer =
        transfers.post(
            owner,
            UUID.randomUUID().toString(),
            source.id(),
            destination.id(),
            new BigDecimal("25.00"),
            LocalDate.of(2026, 12, 10),
            "Protected transfer");
    var expectedSourceHistory = List.of(transfer.sourceTransactionId(), expense.id());
    var expectedDestinationHistory = List.of(transfer.destinationTransactionId());

    assertLedgerStateAfterRejectedTruncate(
        owner,
        source.id(),
        destination.id(),
        expense.id(),
        transfer.id(),
        expectedSourceHistory,
        expectedDestinationHistory);
    assertThatThrownBy(() -> jdbc.execute("TRUNCATE TABLE financial_transactions"))
        .isInstanceOf(DataAccessException.class)
        .hasStackTraceContaining(
            "TRUNCATE is not permitted on protected financial table financial_transactions");
    assertLedgerStateAfterRejectedTruncate(
        owner,
        source.id(),
        destination.id(),
        expense.id(),
        transfer.id(),
        expectedSourceHistory,
        expectedDestinationHistory);

    jdbc.execute(
        "ALTER TABLE financial_transactions DISABLE TRIGGER financial_transactions_reject_truncate");
    try {
      assertThatThrownBy(() -> jdbc.execute("TRUNCATE TABLE financial_transfers CASCADE"))
          .isInstanceOf(DataAccessException.class)
          .hasStackTraceContaining(
              "TRUNCATE is not permitted on protected financial table financial_transfers");
    } finally {
      jdbc.execute(
          "ALTER TABLE financial_transactions ENABLE TRIGGER financial_transactions_reject_truncate");
    }
    assertLedgerStateAfterRejectedTruncate(
        owner,
        source.id(),
        destination.id(),
        expense.id(),
        transfer.id(),
        expectedSourceHistory,
        expectedDestinationHistory);
  }

  private void assertLedgerStateAfterRejectedTruncate(
      ActorId owner,
      UUID sourceAccountId,
      UUID destinationAccountId,
      UUID expenseId,
      UUID transferId,
      List<UUID> expectedSourceHistory,
      List<UUID> expectedDestinationHistory) {
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE id = ? AND owner_id = ?",
                Integer.class,
                expenseId,
                owner.value()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE transfer_id = ?",
                Integer.class,
                transferId))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transfers WHERE id = ? AND owner_id = ?",
                Integer.class,
                transferId,
                owner.value()))
        .isEqualTo(1);
    assertThat(transactions.balance(owner, sourceAccountId)).isEqualByComparingTo("71.00");
    assertThat(transactions.balance(owner, destinationAccountId)).isEqualByComparingTo("45.00");
    assertThat(
            transactions.history(owner, sourceAccountId, null, null, 0, 25).items().stream()
                .map(FinancialTransaction::id)
                .toList())
        .containsExactlyElementsOf(expectedSourceHistory);
    assertThat(
            transactions.history(owner, destinationAccountId, null, null, 0, 25).items().stream()
                .map(FinancialTransaction::id)
                .toList())
        .containsExactlyElementsOf(expectedDestinationHistory);
  }

  @Test
  void internalTransferPostsPairedLegsBalancesAndHistoryWithoutChangingConsolidatedBalance()
      throws Exception {
    String owner = "transfer-user-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var source =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Source",
            "CURRENT",
            CurrencyCode.EUR,
            new BigDecimal("100.00"));
    var destination =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Destination",
            "SAVINGS",
            CurrencyCode.EUR,
            new BigDecimal("20.00"));
    String key = UUID.randomUUID().toString();
    String body =
        "{\"sourceAccountId\":\""
            + source.id()
            + "\",\"destinationAccountId\":\""
            + destination.id()
            + "\",\"amount\":\"25.00\",\"occurredOn\":\"2026-12-10\",\"description\":\"Move savings\"}";

    String response =
        mvc.perform(
                post("/api/v1/transfers")
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value("25.00"))
            .andExpect(jsonPath("$.currency").value("EUR"))
            .andExpect(jsonPath("$.sourceAccountId").value(source.id().toString()))
            .andExpect(jsonPath("$.destinationAccountId").value(destination.id().toString()))
            .andExpect(jsonPath("$.sourceTransactionId").isNotEmpty())
            .andExpect(jsonPath("$.destinationTransactionId").isNotEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher transferIdMatcher = Pattern.compile("\"transferId\":\"([^\"]+)\"").matcher(response);
    assertThat(transferIdMatcher.find()).isTrue();
    UUID transferId = UUID.fromString(transferIdMatcher.group(1));

    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.transferId").value(transferId.toString()));
    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("25.00", "26.00")))
        .andExpect(status().isConflict());

    assertThat(transactions.balance(actor, source.id())).isEqualByComparingTo("75.00");
    assertThat(transactions.balance(actor, destination.id())).isEqualByComparingTo("45.00");
    assertThat(
            transactions
                .balance(actor, source.id())
                .add(transactions.balance(actor, destination.id())))
        .isEqualByComparingTo("120.00");
    var sourceHistory = transactions.history(actor, source.id(), null, null, 0, 25);
    var destinationHistory = transactions.history(actor, destination.id(), null, null, 0, 25);
    assertThat(sourceHistory.items())
        .anySatisfy(
            leg -> {
              assertThat(leg.type()).isEqualTo(TransactionType.TRANSFER_OUT);
              assertThat(leg.transferId()).isEqualTo(transferId);
            });
    assertThat(destinationHistory.items())
        .anySatisfy(
            leg -> {
              assertThat(leg.type()).isEqualTo(TransactionType.TRANSFER_IN);
              assertThat(leg.transferId()).isEqualTo(transferId);
            });
    mvc.perform(
            get("/api/v1/accounts/{id}/transactions", source.id())
                .header("Authorization", TestJwtFactory.authorization(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].type").value("TRANSFER_OUT"))
        .andExpect(jsonPath("$.items[0].transferId").value(transferId.toString()));
    mvc.perform(
            get("/api/v1/accounts/{id}/transactions", destination.id())
                .header("Authorization", TestJwtFactory.authorization(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].type").value("TRANSFER_IN"))
        .andExpect(jsonPath("$.items[0].transferId").value(transferId.toString()));
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE transfer_id = ?",
                Integer.class,
                transferId))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_events WHERE resource_id = ? AND action = 'TRANSFER_POSTED'",
                Integer.class,
                transferId))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ? AND operation_scope = 'transfer.create' AND idempotency_key = ?",
                Integer.class,
                TestJwtFactory.actor(owner).value(),
                key))
        .isEqualTo(1);
  }

  @Test
  void transferAuthorizationAndAmountValidationRejectWithoutWrites() throws Exception {
    String owner = "transfer-boundary-" + UUID.randomUUID();
    ActorId actor = TestJwtFactory.actor(owner);
    var source =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Source",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var destination =
        accounts.create(
            actor,
            UUID.randomUUID().toString(),
            "Destination",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var foreign =
        accounts.create(
            new ActorId("foreign-transfer-user-" + UUID.randomUUID()),
            UUID.randomUUID().toString(),
            "Foreign",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    int[] before = writeCounts(owner);

    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(transferJson(source.id(), source.id(), "1.00")))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(transferJson(source.id(), foreign.id(), "1.00")))
        .andExpect(status().isNotFound());
    for (String amount : new String[] {"0", "-1", "1.001", "1e2"}) {
      mvc.perform(
              post("/api/v1/transfers")
                  .header("Authorization", TestJwtFactory.authorization(owner))
                  .header("Idempotency-Key", UUID.randomUUID().toString())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(transferJson(source.id(), destination.id(), amount)))
          .andExpect(status().isBadRequest());
    }
    mvc.perform(
            post("/api/v1/transfers")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"sourceAccountId\":\""
                        + source.id()
                        + "\",\"destinationAccountId\":\""
                        + destination.id()
                        + "\",\"amount\":1.00,\"occurredOn\":\"2026-12-10\",\"description\":\"Numeric token\"}"))
        .andExpect(status().isBadRequest());

    assertThat(writeCounts(owner)).containsExactly(before);
  }

  @Test
  void transferWritesRollBackWhenSecondLegOrAuditWriteFails() {
    for (String failure : new String[] {"second-leg", "audit"}) {
      String ownerValue = "transfer-rollback-" + failure + "-" + UUID.randomUUID();
      ActorId owner = new ActorId(ownerValue);
      var source =
          accounts.create(
              owner,
              UUID.randomUUID().toString(),
              "Source",
              "CURRENT",
              CurrencyCode.EUR,
              BigDecimal.ZERO);
      var destination =
          accounts.create(
              owner,
              UUID.randomUUID().toString(),
              "Destination",
              "SAVINGS",
              CurrencyCode.EUR,
              BigDecimal.ZERO);
      String key = UUID.randomUUID().toString();
      String constraint =
          "reject_transfer_"
              + failure.replace('-', '_')
              + "_"
              + UUID.randomUUID().toString().replace("-", "");
      String table = failure.equals("audit") ? "audit_events" : "financial_transactions";
      String condition =
          failure.equals("audit")
              ? "action <> 'TRANSFER_POSTED' OR owner_id <> '" + ownerValue + "'"
              : "transaction_type <> 'TRANSFER_IN' OR owner_id <> '" + ownerValue + "'";
      jdbc.execute(
          "ALTER TABLE " + table + " ADD CONSTRAINT " + constraint + " CHECK (" + condition + ")");
      try {
        assertThatThrownBy(
                () ->
                    transfers.post(
                        owner,
                        key,
                        source.id(),
                        destination.id(),
                        new BigDecimal("8.00"),
                        LocalDate.of(2026, 12, 10),
                        "Atomic transfer"))
            .isInstanceOf(DataAccessException.class);
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM financial_transfers WHERE owner_id = ?",
                    Integer.class,
                    ownerValue))
            .isZero();
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ?",
                    Integer.class,
                    ownerValue))
            .isZero();
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ? AND operation_scope = 'transfer.create' AND idempotency_key = ?",
                    Integer.class,
                    ownerValue,
                    key))
            .isZero();
        assertThat(
                jdbc.queryForObject(
                    "SELECT COUNT(*) FROM audit_events WHERE owner_id = ? AND action = 'TRANSFER_POSTED'",
                    Integer.class,
                    ownerValue))
            .isZero();
      } finally {
        jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT " + constraint);
      }
    }
  }

  @Test
  void postgresRejectsMismatchedIncompleteAndDuplicateTransferLegsAtCommit() {
    ActorId owner = new ActorId("transfer-constraints-" + UUID.randomUUID());
    var source =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Source",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var destination =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Destination",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);

    ActorId foreignOwner = new ActorId("transfer-foreign-" + UUID.randomUUID());
    var foreignAccount =
        accounts.create(
            foreignOwner,
            UUID.randomUUID().toString(),
            "Foreign",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    assertThatThrownBy(
            () ->
                insertTransferAggregate(UUID.randomUUID(), owner, source.id(), foreignAccount.id()))
        .isInstanceOf(DataIntegrityViolationException.class);

    for (String invalidAmount : new String[] {"0", "NaN", "Infinity", "1.001"}) {
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "INSERT INTO financial_transfers (id, owner_id, source_account_id, destination_account_id, amount, currency, occurred_on, description, created_at) VALUES (?, ?, ?, ?, ?::numeric, 'EUR', DATE '2026-12-10', 'Invalid fixture', now())",
                      UUID.randomUUID(),
                      owner.value(),
                      source.id(),
                      destination.id(),
                      invalidAmount))
          .isInstanceOf(DataIntegrityViolationException.class);
    }
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO financial_transfers (id, owner_id, source_account_id, destination_account_id, amount, currency, occurred_on, description, created_at) VALUES (?, ?, ?, ?, 1.00, 'EUR', DATE '2026-12-10', 'Same account fixture', now())",
                    UUID.randomUUID(),
                    owner.value(),
                    source.id(),
                    source.id()))
        .isInstanceOf(DataIntegrityViolationException.class);

    UUID incompleteId = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new TransactionTemplate(transactionManager)
                    .execute(
                        status -> {
                          insertTransferAggregate(
                              incompleteId, owner, source.id(), destination.id());
                          insertTransferLeg(
                              UUID.randomUUID(),
                              incompleteId,
                              owner,
                              source.id(),
                              "TRANSFER_OUT",
                              "OUT",
                              "5.00",
                              "Transfer fixture");
                          return null;
                        }))
        .hasStackTraceContaining("matching outbound and inbound legs");

    UUID mismatchedId = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new TransactionTemplate(transactionManager)
                    .execute(
                        status -> {
                          insertTransferAggregate(
                              mismatchedId, owner, source.id(), destination.id());
                          insertTransferLeg(
                              UUID.randomUUID(),
                              mismatchedId,
                              owner,
                              source.id(),
                              "TRANSFER_OUT",
                              "OUT",
                              "5.00",
                              "Transfer fixture");
                          insertTransferLeg(
                              UUID.randomUUID(),
                              mismatchedId,
                              owner,
                              destination.id(),
                              "TRANSFER_IN",
                              "IN",
                              "6.00",
                              "Transfer fixture");
                          return null;
                        }))
        .hasStackTraceContaining("matching outbound and inbound legs");

    UUID duplicateId = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                new TransactionTemplate(transactionManager)
                    .execute(
                        status -> {
                          insertTransferAggregate(
                              duplicateId, owner, source.id(), destination.id());
                          insertTransferLeg(
                              UUID.randomUUID(),
                              duplicateId,
                              owner,
                              source.id(),
                              "TRANSFER_OUT",
                              "OUT",
                              "5.00",
                              "Transfer fixture");
                          insertTransferLeg(
                              UUID.randomUUID(),
                              duplicateId,
                              owner,
                              source.id(),
                              "TRANSFER_OUT",
                              "OUT",
                              "5.00",
                              "Transfer fixture");
                          return null;
                        }))
        .isInstanceOf(RuntimeException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transfers WHERE id IN (?, ?, ?)",
                Integer.class,
                incompleteId,
                mismatchedId,
                duplicateId))
        .isZero();
  }

  @Test
  void transferAndItsLegsRejectUpdateDeleteAndSingleLegReversal() {
    ActorId owner = new ActorId("transfer-immutable-" + UUID.randomUUID());
    var source =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Source",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var destination =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Destination",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var transfer =
        transfers.post(
            owner,
            UUID.randomUUID().toString(),
            source.id(),
            destination.id(),
            new BigDecimal("5.00"),
            LocalDate.of(2026, 12, 10),
            "Immutable transfer");
    UUID sourceLeg = transfer.sourceTransactionId();

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE financial_transfers SET description = 'Changed' WHERE id = ?",
                    transfer.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM financial_transfers WHERE id = ?", transfer.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE financial_transactions SET description = 'Changed' WHERE id = ?",
                    sourceLeg))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM financial_transactions WHERE id = ?", sourceLeg))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO financial_transactions (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, reversal_of_id, correction_reason, created_at) VALUES (?, ?, ?, 'REVERSAL', 5.00, 'EUR', current_date, 'Single transfer leg reversal', ?, 'Not supported', now())",
                    UUID.randomUUID(),
                    owner.value(),
                    source.id(),
                    sourceLeg))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("A transfer leg cannot be reversed individually");

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transfers WHERE id = ?",
                Integer.class,
                transfer.id()))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_transactions WHERE transfer_id = ?",
                Integer.class,
                transfer.id()))
        .isEqualTo(2);
  }

  private String transferJson(UUID source, UUID destination, String amount) {
    return "{\"sourceAccountId\":\""
        + source
        + "\",\"destinationAccountId\":\""
        + destination
        + "\",\"amount\":\""
        + amount
        + "\",\"occurredOn\":\"2026-12-10\",\"description\":\"Boundary transfer\"}";
  }

  private void insertTransferAggregate(
      UUID transferId, ActorId owner, UUID source, UUID destination) {
    jdbc.update(
        "INSERT INTO financial_transfers (id, owner_id, source_account_id, destination_account_id, amount, currency, occurred_on, description, created_at) VALUES (?, ?, ?, ?, 5.00, 'EUR', DATE '2026-12-10', 'Transfer fixture', now())",
        transferId,
        owner.value(),
        source,
        destination);
  }

  private void insertTransferLeg(
      UUID transactionId,
      UUID transferId,
      ActorId owner,
      UUID accountId,
      String type,
      String role,
      String amount,
      String description) {
    jdbc.update(
        "INSERT INTO financial_transactions (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, created_at, transfer_id, transfer_leg) VALUES (?, ?, ?, ?, ?::numeric, 'EUR', DATE '2026-12-10', ?, now(), ?, ?)",
        transactionId,
        owner.value(),
        accountId,
        type,
        amount,
        description,
        transferId,
        role);
  }

  @Test
  void ownerScopedQueriesConcealAnotherUsersAccount() {
    ActorId ownerA = new ActorId("owner-a-" + UUID.randomUUID());
    ActorId ownerB = new ActorId("owner-b-" + UUID.randomUUID());
    var accountB =
        accounts.create(
            ownerB,
            UUID.randomUUID().toString(),
            "Private",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);

    assertThatThrownBy(() -> accounts.get(ownerA, accountB.id()))
        .isInstanceOf(com.nexofinanti.core.shared.api.ResourceNotFoundException.class);
    assertThatThrownBy(() -> transactions.history(ownerA, accountB.id(), null, null, 0, 25))
        .isInstanceOf(com.nexofinanti.core.shared.api.ResourceNotFoundException.class);
  }

  @Test
  void identicalSubjectFromDifferentIssuersHasSeparateOwnershipScope() {
    var identity = new com.nexofinanti.core.identity.OidcActorIdentity();
    ActorId issuerA = identity.from("https://issuer-a.example.test", "same-subject");
    ActorId issuerB = identity.from("https://issuer-b.example.test", "same-subject");
    var account =
        accounts.create(
            issuerA,
            UUID.randomUUID().toString(),
            "Issuer scoped",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);

    assertThatThrownBy(() -> accounts.get(issuerB, account.id()))
        .isInstanceOf(com.nexofinanti.core.shared.api.ResourceNotFoundException.class);
  }

  @Test
  void historyHasStablePaginationAndInclusiveDateFilters() {
    ActorId owner = new ActorId("history-user-" + UUID.randomUUID());
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Daily",
            "CASH",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    for (int day = 1; day <= 3; day++) {
      transactions.record(
          owner,
          account.id(),
          UUID.randomUUID().toString(),
          TransactionType.INCOME,
          BigDecimal.valueOf(day),
          LocalDate.of(2026, 12, day),
          "Entry " + day,
          null);
    }

    var page =
        transactions.history(
            owner, account.id(), LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3), 0, 1);
    assertThat(page.total()).isEqualTo(2);
    assertThat(page.items()).hasSize(1);
    assertThat(page.items().getFirst().occurredOn()).isEqualTo(LocalDate.of(2026, 12, 3));
  }

  @Test
  void httpApiRequiresAuthenticationAndDoesNotTrustClientUserIdHeader() throws Exception {
    mvc.perform(get("/api/v1/accounts")).andExpect(status().isUnauthorized());

    ActorId userB = TestJwtFactory.actor("http-user-b-" + UUID.randomUUID());
    var accountB =
        accounts.create(
            userB,
            UUID.randomUUID().toString(),
            "Private",
            "SAVINGS",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    mvc.perform(
            get("/api/v1/accounts")
                .header("X-User-Id", userB.value())
                .header(
                    "Authorization",
                    TestJwtFactory.authorization("http-user-a-" + UUID.randomUUID())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isEmpty());
    mvc.perform(
            get("/api/v1/accounts/{id}", accountB.id())
                .header("X-User-Id", userB.value())
                .header(
                    "Authorization",
                    TestJwtFactory.authorization("http-user-a-" + UUID.randomUUID())))
        .andExpect(status().isNotFound());

    mvc.perform(
            post("/api/v1/accounts/{id}/transactions", accountB.id())
                .header("X-User-Id", userB.value())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"type\":\"INCOME\",\"amount\":\"10\",\"occurredOn\":\"2026-12-01\",\"description\":\"Unauthorized\"}")
                .header(
                    "Authorization",
                    TestJwtFactory.authorization("http-user-a-" + UUID.randomUUID())))
        .andExpect(status().isNotFound());
  }

  @Test
  void httpCreateAccountAndTransactionReturnsDerivedBalance() throws Exception {
    String owner = "http-financial-user-" + UUID.randomUUID();
    String accountJson =
        """
                {"name":"Daily","type":"CURRENT","currency":"EUR","openingBalance":"100.00"}
                """;
    String accountBody =
        mvc.perform(
                post("/api/v1/accounts")
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(accountJson))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.openingBalance").value("100.00"))
            .andExpect(jsonPath("$.balance").value("100.00"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher idMatcher = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(accountBody);
    assertThat(idMatcher.find()).isTrue();
    UUID accountId = UUID.fromString(idMatcher.group(1));
    String transactionJson =
        """
                {"type":"EXPENSE","amount":"12.50","occurredOn":"2026-12-01","description":"Groceries"}
                """;
    mvc.perform(
            post("/api/v1/accounts/{id}/transactions", accountId)
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(transactionJson))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.amount").value("12.50"));
    mvc.perform(
            get("/api/v1/accounts/{id}/balance", accountId)
                .header("Authorization", TestJwtFactory.authorization(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value("87.50"));
  }

  @Test
  void httpMoneyStringsNormalizeAndEquivalentRepresentationsReplayIdempotently() throws Exception {
    String owner = "money-contract-user-" + UUID.randomUUID();
    String accountKey = UUID.randomUUID().toString();
    String accountBody =
        mvc.perform(
                post("/api/v1/accounts")
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", accountKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"name\":\"Canonical\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":\"10\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.openingBalance").value("10.00"))
            .andExpect(jsonPath("$.balance").value("10.00"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher accountIdMatcher = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(accountBody);
    assertThat(accountIdMatcher.find()).isTrue();
    UUID accountId = UUID.fromString(accountIdMatcher.group(1));

    String accountReplayBody =
        mvc.perform(
                post("/api/v1/accounts")
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", accountKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"name\":\"Canonical\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":\"10.00\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher replayedAccountId = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(accountReplayBody);
    assertThat(replayedAccountId.find()).isTrue();
    assertThat(UUID.fromString(replayedAccountId.group(1))).isEqualTo(accountId);

    String transactionKey = UUID.randomUUID().toString();
    String transactionBody =
        mvc.perform(
                post("/api/v1/accounts/{id}/transactions", accountId)
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", transactionKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"type\":\"INCOME\",\"amount\":\"1.5\",\"occurredOn\":\"2026-12-01\",\"description\":\"Canonical income\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.amount").value("1.50"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher transactionIdMatcher = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(transactionBody);
    assertThat(transactionIdMatcher.find()).isTrue();
    UUID transactionId = UUID.fromString(transactionIdMatcher.group(1));

    String replayedTransactionBody =
        mvc.perform(
                post("/api/v1/accounts/{id}/transactions", accountId)
                    .header("Authorization", TestJwtFactory.authorization(owner))
                    .header("Idempotency-Key", transactionKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"type\":\"INCOME\",\"amount\":\"1.50\",\"occurredOn\":\"2026-12-01\",\"description\":\"Canonical income\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Matcher replayedTransactionId =
        Pattern.compile("\"id\":\"([^\"]+)\"").matcher(replayedTransactionBody);
    assertThat(replayedTransactionId.find()).isTrue();
    assertThat(UUID.fromString(replayedTransactionId.group(1))).isEqualTo(transactionId);

    mvc.perform(
            get("/api/v1/accounts/{id}/balance", accountId)
                .header("Authorization", TestJwtFactory.authorization(owner)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value("11.50"));

    mvc.perform(
            post("/api/v1/accounts")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Negative opening\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":\"-10.25\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.openingBalance").value("-10.25"))
        .andExpect(jsonPath("$.balance").value("-10.25"));
  }

  @Test
  void httpMoneyFieldsRejectNumericTokensAndExcessPrecisionWithoutWrites() throws Exception {
    String owner = "invalid-money-user-" + UUID.randomUUID();
    var account =
        accounts.create(
            TestJwtFactory.actor(owner),
            UUID.randomUUID().toString(),
            "Money validation",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    int[] before = writeCounts(owner);

    for (String invalidAccountBody :
        new String[] {
          "{\"name\":\"Numeric\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":10.00}",
          "{\"name\":\"Precision\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":\"10.234\"}"
        }) {
      mvc.perform(
              post("/api/v1/accounts")
                  .header("Authorization", TestJwtFactory.authorization(owner))
                  .header("Idempotency-Key", UUID.randomUUID().toString())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(invalidAccountBody))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("The request is invalid"));
    }

    for (String invalidTransactionAmount : new String[] {"1.00", "\"1.234\"", "\"-1.00\""}) {
      mvc.perform(
              post("/api/v1/accounts/{id}/transactions", account.id())
                  .header("Authorization", TestJwtFactory.authorization(owner))
                  .header("Idempotency-Key", UUID.randomUUID().toString())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"type\":\"INCOME\",\"amount\":"
                          + invalidTransactionAmount
                          + ",\"occurredOn\":\"2026-12-01\",\"description\":\"Invalid amount\"}"))
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("The request is invalid"));
    }

    assertThat(writeCounts(owner)).containsExactly(before);
  }

  @Test
  void idempotencyHeaderValidationRejectsInvalidKeysBeforeAnyWrites() throws Exception {
    String owner = "idempotency-header-user-" + UUID.randomUUID();
    var account =
        accounts.create(
            TestJwtFactory.actor(owner),
            UUID.randomUUID().toString(),
            "Header test",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    String transactionJson =
        """
                {"type":"INCOME","amount":"10","occurredOn":"2026-12-01","description":"Header test"}
                """;
    String[] paths = {
      "/api/v1/accounts", "/api/v1/categories", "/api/v1/accounts/" + account.id() + "/transactions"
    };
    String[] bodies = {
      "{\"name\":\"Header Account\",\"type\":\"CURRENT\",\"currency\":\"EUR\",\"openingBalance\":\"0\"}",
      "{\"name\":\"Header Category\",\"type\":\"INCOME\"}",
      transactionJson
    };
    int[] before = writeCounts(owner);

    for (int endpoint = 0; endpoint < paths.length; endpoint++) {
      for (String invalidKey : new String[] {null, "", "   ", "x".repeat(129)}) {
        var request =
            post(paths[endpoint])
                .header("Authorization", TestJwtFactory.authorization(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bodies[endpoint]);
        if (invalidKey != null) {
          request.header("Idempotency-Key", invalidKey);
        }
        mvc.perform(request).andExpect(status().isBadRequest());
      }
    }

    assertThat(writeCounts(owner)).containsExactly(before);
    mvc.perform(
            post("/api/v1/categories")
                .header("Authorization", TestJwtFactory.authorization(owner))
                .header("Idempotency-Key", "k".repeat(128))
                .contentType(MediaType.APPLICATION_JSON)
                .content(bodies[1]))
        .andExpect(status().isCreated());
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM financial_categories WHERE owner_id = ? AND name = 'Header Category'",
                Integer.class,
                TestJwtFactory.actor(owner).value()))
        .isEqualTo(1);
  }

  private int[] writeCounts(String owner) {
    return new int[] {
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM financial_accounts WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value()),
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM financial_categories WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value()),
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM financial_transactions WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value()),
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM financial_transfers WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value()),
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM idempotency_records WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value()),
      jdbc.queryForObject(
          "SELECT COUNT(*) FROM audit_events WHERE owner_id = ?",
          Integer.class,
          TestJwtFactory.actor(owner).value())
    };
  }

  @Test
  void accountTypeRequiresCodeSyntaxWithoutAssumingAnUnapprovedTypeList() throws Exception {
    mvc.perform(
            post("/api/v1/accounts")
                .header("Authorization", TestJwtFactory.authorization("type-validation-user"))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Invalid\",\"type\":\"current\",\"currency\":\"EUR\",\"openingBalance\":\"0\"}"))
        .andExpect(status().isBadRequest());

    mvc.perform(
            post("/api/v1/accounts")
                .header("Authorization", TestJwtFactory.authorization("type-validation-user"))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"Custom\",\"type\":\"CUSTOM_LEDGER\",\"currency\":\"EUR\",\"openingBalance\":\"0\"}"))
        .andExpect(status().isCreated());
  }
}
