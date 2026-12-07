package com.upi.payment.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentInstructionPayload {

    @NotBlank(message = "senderVpa is required")
    @Size(max = 100, message = "senderVpa is too long")
    private String senderVpa;

    @NotBlank(message = "receiverVpa is required")
    @Size(max = 100, message = "receiverVpa is too long")
    private String receiverVpa;

    @NotNull(message = "amount is required")
    @DecimalMin(value = "0.01", inclusive = true, message = "amount must be greater than 0")
    @Digits(integer = 17, fraction = 2, message = "amount must have at most 2 decimal places")
    private BigDecimal amount;

    @Size(max = 128, message = "pinHash is too long")
    private String pinHash;

    @NotBlank(message = "nonce is required")
    @Size(max = 100, message = "nonce is too long")
    private String nonce;

    @NotNull(message = "signedAt is required")
    private Long signedAt;
}
