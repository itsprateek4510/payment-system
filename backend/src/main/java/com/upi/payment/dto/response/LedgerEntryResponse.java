package com.upi.payment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class LedgerEntryResponse {
    private UUID id;
    private UUID transactionId;
    private String accountVpa;
    private String direction;
    private BigDecimal amount;
    private BigDecimal balanceAfter;
    private Instant createdAt;
}
