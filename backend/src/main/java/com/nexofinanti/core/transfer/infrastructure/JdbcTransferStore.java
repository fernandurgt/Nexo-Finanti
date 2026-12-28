package com.nexofinanti.core.transfer.infrastructure;

import com.nexofinanti.core.account.domain.CurrencyCode;
import com.nexofinanti.core.account.domain.Money;
import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transfer.application.TransferRepository;
import com.nexofinanti.core.transfer.domain.FinancialTransfer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcTransferStore implements TransferRepository {
  private static final RowMapper<FinancialTransfer> TRANSFER_MAPPER =
      JdbcTransferStore::mapTransfer;
  private final JdbcTemplate jdbc;

  public JdbcTransferStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void insert(FinancialTransfer transfer) {
    jdbc.update(
        "INSERT INTO financial_transfers (id, owner_id, source_account_id, destination_account_id, amount, currency, occurred_on, description, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        transfer.id(),
        transfer.ownerId().value(),
        transfer.sourceAccountId(),
        transfer.destinationAccountId(),
        transfer.amount().amount(),
        transfer.amount().currency().name(),
        transfer.occurredOn(),
        transfer.description(),
        Timestamp.from(transfer.createdAt()));
  }

  @Override
  public Optional<FinancialTransfer> find(UUID transferId, ActorId ownerId) {
    return jdbc
        .query(
            """
                SELECT f.*, source_leg.id AS source_transaction_id,
                       destination_leg.id AS destination_transaction_id
                FROM financial_transfers f
                JOIN financial_transactions source_leg
                  ON source_leg.transfer_id = f.id AND source_leg.transfer_leg = 'OUT'
                JOIN financial_transactions destination_leg
                  ON destination_leg.transfer_id = f.id AND destination_leg.transfer_leg = 'IN'
                WHERE f.id = ? AND f.owner_id = ?
                """,
            TRANSFER_MAPPER,
            transferId,
            ownerId.value())
        .stream()
        .findFirst();
  }

  private static FinancialTransfer mapTransfer(ResultSet rs, int row) throws SQLException {
    return new FinancialTransfer(
        rs.getObject("id", UUID.class),
        new ActorId(rs.getString("owner_id")),
        rs.getObject("source_account_id", UUID.class),
        rs.getObject("destination_account_id", UUID.class),
        new Money(rs.getBigDecimal("amount"), CurrencyCode.valueOf(rs.getString("currency"))),
        rs.getObject("occurred_on", java.time.LocalDate.class),
        rs.getString("description"),
        rs.getTimestamp("created_at").toInstant(),
        rs.getObject("source_transaction_id", UUID.class),
        rs.getObject("destination_transaction_id", UUID.class));
  }
}
