package com.nexofinanti.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexofinanti.core.account.application.AccountService;
import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transaction.application.CategoryService;
import com.nexofinanti.core.transaction.application.TransactionService;
import com.nexofinanti.core.transaction.domain.TransactionType;
import com.nexofinanti.core.transfer.application.TransferService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(TestOidcSecurityConfiguration.class)
class RuntimeDatabasePrivilegesIntegrationTest {
  @Container
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>("postgres:17-alpine")
          .withDatabaseName("nexofinanti")
          .withUsername("nexofinanti_test")
          .withPassword("test-only-admin-password")
          .withInitScript("db/runtime-role-bootstrap.sql");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry properties) {
    properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    properties.add("spring.datasource.username", () -> "nexofinanti_app");
    properties.add("spring.datasource.password", () -> "test-runtime-password");
    properties.add("spring.flyway.enabled", () -> true);
    properties.add("spring.flyway.user", () -> "nexofinanti_migrator");
    properties.add("spring.flyway.password", () -> "test-migration-password");
  }

  @Autowired AccountService accounts;
  @Autowired CategoryService categories;
  @Autowired TransactionService transactions;
  @Autowired TransferService transfers;
  @Autowired JdbcTemplate jdbc;

  @Test
  void runtimeRoleSupportsFinancialWorkflowsAndDeferredTransferTriggers() {
    ActorId owner = new ActorId("runtime-role-" + UUID.randomUUID());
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
            BigDecimal.ZERO);
    var category =
        categories.create(owner, UUID.randomUUID().toString(), "Food", TransactionType.EXPENSE);

    var expense =
        transactions.record(
            owner,
            source.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("10.00"),
            LocalDate.of(2026, 12, 1),
            "Groceries",
            category.id());

    var transfer =
        transfers.post(
            owner,
            UUID.randomUUID().toString(),
            source.id(),
            destination.id(),
            new BigDecimal("25.00"),
            LocalDate.of(2026, 12, 2),
            "Savings transfer");
    var reversal =
        transactions.reverse(
            owner,
            source.id(),
            expense.id(),
            UUID.randomUUID().toString(),
            LocalDate.of(2026, 12, 3),
            "Correct mistaken expense");

    assertThat(reversal.type()).isEqualTo(TransactionType.REVERSAL);
    assertThat(transactions.balance(owner, source.id())).isEqualByComparingTo("75.00");
    assertThat(transactions.balance(owner, destination.id())).isEqualByComparingTo("25.00");
    assertThat(transfer.id()).isNotNull();
  }

  @Test
  void runtimeRoleHasOnlyTheExplicitTableAndSchemaPrivileges() {
    assertThat(jdbc.queryForObject("SELECT current_user", String.class))
        .isEqualTo("nexofinanti_app");
    assertThat(
            jdbc.queryForObject(
                "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'public'",
                String.class))
        .isEqualTo("nexofinanti_migrator");
    assertThat(
            jdbc.queryForObject(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'public' AND tablename = 'financial_accounts'",
                String.class))
        .isEqualTo("nexofinanti_migrator");

    assertThat(schemaPrivilege("USAGE")).isTrue();
    assertThat(schemaPrivilege("CREATE")).isFalse();
    assertThat(databasePrivilege("CONNECT")).isTrue();
    assertThat(databasePrivilege("TEMP")).isFalse();
    assertThat(databasePrivilege("CREATE")).isFalse();

    assertTablePrivileges("financial_accounts", true, true);
    assertTablePrivileges("financial_categories", true, true);
    assertTablePrivileges("financial_transactions", true, true);
    assertTablePrivileges("financial_transfers", true, true);
    assertTablePrivileges("idempotency_records", true, true);
    assertTablePrivileges("audit_events", false, true);

    assertThat(columnPrivilege("idempotency_records", "response_type", "UPDATE")).isTrue();
    assertThat(columnPrivilege("idempotency_records", "response_id", "UPDATE")).isTrue();
    for (String column :
        new String[] {
          "id",
          "owner_id",
          "operation_scope",
          "idempotency_key",
          "request_fingerprint",
          "created_at"
        }) {
      assertThat(columnPrivilege("idempotency_records", column, "UPDATE"))
          .as("runtime role must not update idempotency column %s", column)
          .isFalse();
    }

    for (String privilege :
        new String[] {
          "SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE", "REFERENCES", "TRIGGER"
        }) {
      assertThat(tablePrivilege("flyway_schema_history", privilege))
          .as("runtime role must not have %s on Flyway history", privilege)
          .isFalse();
    }
    assertThat(tablePrivilege("audit_events", "SELECT")).isFalse();
    for (String triggerFunction :
        new String[] {
          "reject_posted_transaction_mutation()",
          "reject_audit_event_mutation()",
          "reject_financial_transfer_mutation()",
          "reject_transfer_leg_reversal()",
          "enforce_complete_financial_transfer()",
          "reject_financial_ledger_truncate()",
          "enforce_full_transaction_reversal()"
        }) {
      assertThat(
              jdbc.queryForObject(
                  "SELECT has_function_privilege(current_user, 'public.' || ?, 'EXECUTE')",
                  Boolean.class,
                  triggerFunction))
          .as("runtime role must not execute trigger function %s directly", triggerFunction)
          .isFalse();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolreplication AND NOT rolbypassrls AND rolcanlogin AND NOT rolinherit FROM pg_roles WHERE rolname = current_user",
                Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member = (SELECT oid FROM pg_roles WHERE rolname = current_user) OR roleid = (SELECT oid FROM pg_roles WHERE rolname = current_user))",
                Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolreplication AND NOT rolbypassrls AND rolcanlogin AND NOT rolinherit FROM pg_roles WHERE rolname = 'nexofinanti_migrator'",
                Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT NOT EXISTS (SELECT 1 FROM pg_auth_members WHERE member = (SELECT oid FROM pg_roles WHERE rolname = 'nexofinanti_migrator') OR roleid = (SELECT oid FROM pg_roles WHERE rolname = 'nexofinanti_migrator'))",
                Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = current_database() AND datdba = (SELECT oid FROM pg_roles WHERE rolname = 'nexofinanti_migrator'))",
                Boolean.class))
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relowner = (SELECT oid FROM pg_roles WHERE rolname = current_user)",
                Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_proc WHERE pronamespace = 'public'::regnamespace AND proowner = (SELECT oid FROM pg_roles WHERE rolname = current_user)",
                Integer.class))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace AND relkind = 'S'",
                Integer.class))
        .isZero();
  }

  @Test
  void runtimeRoleCannotMutateLedgerRowsOrRunDdl() {
    ActorId owner = new ActorId("runtime-denied-" + UUID.randomUUID());
    var account =
        accounts.create(
            owner,
            UUID.randomUUID().toString(),
            "Protected",
            "CURRENT",
            CurrencyCode.EUR,
            BigDecimal.ZERO);
    var transaction =
        transactions.record(
            owner,
            account.id(),
            UUID.randomUUID().toString(),
            TransactionType.EXPENSE,
            new BigDecimal("3.00"),
            LocalDate.of(2026, 12, 3),
            "Protected row",
            null);

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE financial_transactions SET description = 'Tampered' WHERE id = ?",
                    transaction.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.update("DELETE FROM financial_transactions WHERE id = ?", transaction.id()))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(() -> jdbc.execute("TRUNCATE TABLE financial_transactions"))
        .isInstanceOf(DataAccessException.class);
    assertThatThrownBy(
            () -> jdbc.execute("CREATE TABLE public.runtime_role_forbidden (id INTEGER)"))
        .isInstanceOf(DataAccessException.class);
  }

  private boolean tablePrivilege(String table, String privilege) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT has_table_privilege(current_user, 'public.' || ?, ?)",
            Boolean.class,
            table,
            privilege));
  }

  private void assertTablePrivileges(String table, boolean select, boolean insert) {
    assertThat(tablePrivilege(table, "SELECT")).isEqualTo(select);
    assertThat(tablePrivilege(table, "INSERT")).isEqualTo(insert);
    assertThat(tablePrivilege(table, "DELETE")).isFalse();
    assertThat(tablePrivilege(table, "TRUNCATE")).isFalse();
    assertThat(tablePrivilege(table, "REFERENCES")).isFalse();
    assertThat(tablePrivilege(table, "TRIGGER")).isFalse();
    if (!"idempotency_records".equals(table)) {
      assertThat(tablePrivilege(table, "UPDATE")).isFalse();
    }
  }

  private boolean columnPrivilege(String table, String column, String privilege) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT has_column_privilege(current_user, 'public.' || ?, ?, ?)",
            Boolean.class,
            table,
            column,
            privilege));
  }

  private boolean schemaPrivilege(String privilege) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT has_schema_privilege(current_user, 'public', ?)", Boolean.class, privilege));
  }

  private boolean databasePrivilege(String privilege) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT has_database_privilege(current_user, current_database(), ?)",
            Boolean.class,
            privilege));
  }
}
