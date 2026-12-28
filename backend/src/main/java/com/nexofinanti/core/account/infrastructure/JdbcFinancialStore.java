package com.nexofinanti.core.account.infrastructure;

import com.nexofinanti.core.account.application.AccountRepository;
import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.FinancialAccount;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transaction.application.CategoryRepository;
import com.nexofinanti.core.transaction.application.TransactionRepository;
import com.nexofinanti.core.transaction.domain.FinancialCategory;
import com.nexofinanti.core.transaction.domain.FinancialTransaction;
import com.nexofinanti.core.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcFinancialStore
    implements AccountRepository, TransactionRepository, CategoryRepository {
  private static final RowMapper<FinancialAccount> ACCOUNT_MAPPER = JdbcFinancialStore::mapAccount;
  private static final RowMapper<FinancialTransaction> TRANSACTION_MAPPER =
      JdbcFinancialStore::mapTransaction;
  private final JdbcTemplate jdbc;

  public JdbcFinancialStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void insert(FinancialAccount account) {
    jdbc.update(
        "INSERT INTO financial_accounts (id, owner_id, name, account_type, currency, opening_balance, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
        account.id(),
        account.ownerId().value(),
        account.name(),
        account.type(),
        account.openingBalance().currency().name(),
        account.openingBalance().amount(),
        Timestamp.from(account.createdAt()));
  }

  @Override
  public Optional<FinancialAccount> findAccount(UUID accountId, ActorId ownerId) {
    return jdbc
        .query(
            "SELECT id, owner_id, name, account_type, currency, opening_balance, created_at FROM financial_accounts WHERE id = ? AND owner_id = ?",
            ACCOUNT_MAPPER,
            accountId,
            ownerId.value())
        .stream()
        .findFirst();
  }

  @Override
  public List<FinancialAccount> findAll(ActorId ownerId) {
    return jdbc.query(
        "SELECT id, owner_id, name, account_type, currency, opening_balance, created_at FROM financial_accounts WHERE owner_id = ? ORDER BY created_at, id",
        ACCOUNT_MAPPER,
        ownerId.value());
  }

  @Override
  public BigDecimal balance(UUID accountId, ActorId ownerId) {
    return jdbc.queryForObject(
        """
                SELECT a.opening_balance + COALESCE(SUM(CASE t.transaction_type
                    WHEN 'INCOME' THEN t.amount
                    WHEN 'EXPENSE' THEN -t.amount
                    WHEN 'TRANSFER_IN' THEN t.amount
                    WHEN 'TRANSFER_OUT' THEN -t.amount
                    WHEN 'REVERSAL' THEN CASE original.transaction_type
                        WHEN 'INCOME' THEN -t.amount WHEN 'EXPENSE' THEN t.amount ELSE 0 END
                    ELSE 0 END), 0)
                FROM financial_accounts a
                LEFT JOIN financial_transactions t ON t.account_id = a.id AND t.owner_id = a.owner_id AND t.currency = a.currency
                LEFT JOIN financial_transactions original ON original.id = t.reversal_of_id AND original.owner_id = t.owner_id
                WHERE a.id = ? AND a.owner_id = ? GROUP BY a.opening_balance
                """,
        BigDecimal.class,
        accountId,
        ownerId.value());
  }

  @Override
  public void insert(FinancialTransaction transaction) {
    jdbc.update(
        """
                INSERT INTO financial_transactions
                    (id, owner_id, account_id, transaction_type, amount, currency, occurred_on, description, category_id,
                     reversal_of_id, correction_reason, transfer_id, transfer_leg, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
        transaction.id(),
        transaction.ownerId().value(),
        transaction.accountId(),
        transaction.type().name(),
        transaction.amount().amount(),
        transaction.amount().currency().name(),
        transaction.occurredOn(),
        transaction.description(),
        transaction.categoryId(),
        transaction.reversalOfId(),
        transaction.correctionReason(),
        transaction.transferId(),
        transferLeg(transaction.type()),
        Timestamp.from(transaction.createdAt()));
  }

  @Override
  public Optional<FinancialTransaction> findTransaction(UUID id, ActorId ownerId) {
    return jdbc
        .query(
            "SELECT * FROM financial_transactions WHERE id = ? AND owner_id = ?",
            TRANSACTION_MAPPER,
            id,
            ownerId.value())
        .stream()
        .findFirst();
  }

  @Override
  public Optional<FinancialTransaction> findTransactionByIdempotencyResponse(
      UUID id, ActorId ownerId) {
    return findTransaction(id, ownerId);
  }

  @Override
  public List<FinancialTransaction> findForAccount(
      ActorId ownerId, UUID accountId, LocalDate from, LocalDate to, int limit, long offset) {
    Query query =
        historyQuery(
            "SELECT *",
            ownerId,
            accountId,
            from,
            to,
            " ORDER BY occurred_on DESC, created_at DESC, id DESC LIMIT ? OFFSET ?");
    query.parameters().add(limit);
    query.parameters().add(offset);
    return jdbc.query(query.sql(), TRANSACTION_MAPPER, query.parameters().toArray());
  }

  @Override
  public long countForAccount(ActorId ownerId, UUID accountId, LocalDate from, LocalDate to) {
    Query query = historyQuery("SELECT COUNT(*)", ownerId, accountId, from, to, "");
    Long result = jdbc.queryForObject(query.sql(), Long.class, query.parameters().toArray());
    return result == null ? 0 : result;
  }

  @Override
  public boolean hasReversal(ActorId ownerId, UUID transactionId) {
    Boolean result =
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM financial_transactions WHERE owner_id = ? AND reversal_of_id = ?)",
            Boolean.class,
            ownerId.value(),
            transactionId);
    return Boolean.TRUE.equals(result);
  }

  @Override
  public void insert(FinancialCategory category) {
    jdbc.update(
        "INSERT INTO financial_categories (id, owner_id, name, category_type, created_at) VALUES (?, ?, ?, ?, ?)",
        category.id(),
        category.ownerId().value(),
        category.name(),
        category.type().name(),
        Timestamp.from(category.createdAt()));
  }

  @Override
  public List<FinancialCategory> findAllCategories(ActorId ownerId) {
    return jdbc.query(
        "SELECT id, owner_id, name, category_type, created_at FROM financial_categories WHERE owner_id = ? ORDER BY category_type, name, id",
        (rs, row) ->
            new FinancialCategory(
                rs.getObject("id", UUID.class),
                new ActorId(rs.getString("owner_id")),
                rs.getString("name"),
                TransactionType.valueOf(rs.getString("category_type")),
                rs.getTimestamp("created_at").toInstant()),
        ownerId.value());
  }

  @Override
  public Optional<FinancialCategory> find(UUID categoryId, ActorId ownerId) {
    return jdbc
        .query(
            "SELECT id, owner_id, name, category_type, created_at FROM financial_categories WHERE id = ? AND owner_id = ?",
            (rs, row) ->
                new FinancialCategory(
                    rs.getObject("id", UUID.class),
                    new ActorId(rs.getString("owner_id")),
                    rs.getString("name"),
                    TransactionType.valueOf(rs.getString("category_type")),
                    rs.getTimestamp("created_at").toInstant()),
            categoryId,
            ownerId.value())
        .stream()
        .findFirst();
  }

  @Override
  public boolean exists(UUID categoryId, ActorId ownerId, TransactionType type) {
    if (type == TransactionType.REVERSAL) return false;
    Boolean result =
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM financial_categories WHERE id = ? AND owner_id = ? AND category_type = ?)",
            Boolean.class,
            categoryId,
            ownerId.value(),
            type.name());
    return Boolean.TRUE.equals(result);
  }

  private Query historyQuery(
      String select, ActorId ownerId, UUID accountId, LocalDate from, LocalDate to, String suffix) {
    StringBuilder sql =
        new StringBuilder(select)
            .append(" FROM financial_transactions WHERE owner_id = ? AND account_id = ?");
    List<Object> parameters = new ArrayList<>(List.of(ownerId.value(), accountId));
    if (from != null) {
      sql.append(" AND occurred_on >= ?");
      parameters.add(from);
    }
    if (to != null) {
      sql.append(" AND occurred_on <= ?");
      parameters.add(to);
    }
    sql.append(suffix);
    return new Query(sql.toString(), parameters);
  }

  private static FinancialAccount mapAccount(ResultSet rs, int row) throws SQLException {
    return new FinancialAccount(
        rs.getObject("id", UUID.class),
        new ActorId(rs.getString("owner_id")),
        rs.getString("name"),
        rs.getString("account_type"),
        new Money(
            rs.getBigDecimal("opening_balance"), CurrencyCode.valueOf(rs.getString("currency"))),
        rs.getTimestamp("created_at").toInstant());
  }

  private static FinancialTransaction mapTransaction(ResultSet rs, int row) throws SQLException {
    return new FinancialTransaction(
        rs.getObject("id", UUID.class),
        new ActorId(rs.getString("owner_id")),
        rs.getObject("account_id", UUID.class),
        TransactionType.valueOf(rs.getString("transaction_type")),
        new Money(rs.getBigDecimal("amount"), CurrencyCode.valueOf(rs.getString("currency"))),
        rs.getObject("occurred_on", LocalDate.class),
        rs.getString("description"),
        rs.getObject("category_id", UUID.class),
        rs.getObject("reversal_of_id", UUID.class),
        rs.getString("correction_reason"),
        rs.getObject("transfer_id", UUID.class),
        rs.getTimestamp("created_at").toInstant());
  }

  private static String transferLeg(TransactionType type) {
    return switch (type) {
      case TRANSFER_OUT -> "OUT";
      case TRANSFER_IN -> "IN";
      default -> null;
    };
  }

  private record Query(String sql, List<Object> parameters) {}
}
