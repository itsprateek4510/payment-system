package com.upi.payment.dto.response;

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
public class QrPaymentResponse {
    private UUID paymentId;
    private String receiverVpa;
    private String receiverName;
    private BigDecimal amount;
    private String currency;
    private String note;
    private String qrPayload;
    private Instant expiresAt;


}
