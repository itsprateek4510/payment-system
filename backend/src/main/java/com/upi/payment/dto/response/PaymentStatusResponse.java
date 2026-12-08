package com.upi.payment.dto.response;

import com.upi.payment.model.enums.TransactionStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentStatusResponse {

    private UUID paymentId;
    private String packetHash;
    private String senderVpa;
    private String receiverVpa;
    private BigDecimal amount;
    private String currency;
    private TransactionStatus status;
    private String message;
    private Instant settledAt;
    private String requestStatus;
    private String receiverName;
    private String note;
    private Instant expiresAt;
    private Instant createdAt;
}
