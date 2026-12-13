package com.nexofinanti.core.transfer.application;

import com.nexofinanti.core.identity.ActorId;
import com.nexofinanti.core.transfer.domain.FinancialTransfer;
import java.util.Optional;
import java.util.UUID;

public interface TransferRepository {
  void insert(FinancialTransfer transfer);

  Optional<FinancialTransfer> find(UUID transferId, ActorId ownerId);
}
