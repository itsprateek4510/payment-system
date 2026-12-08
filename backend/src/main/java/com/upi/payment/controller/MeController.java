package com.upi.payment.controller;

import com.upi.payment.dto.request.ConfirmPaymentRequest;
import com.upi.payment.dto.request.CreatePaymentQrRequest;
import com.upi.payment.dto.response.*;
import com.upi.payment.service.AccountService;
import com.upi.payment.service.PaymentService;
import com.upi.payment.service.TransactionService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Per-user endpoints. The acting VPA always comes from the JWT, never from the request body. */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MeController {
    private final AccountService accountService;
    private final TransactionService transactionService;
    private final PaymentService paymentService;

    @Getter @Setter @NoArgsConstructor
    public static class MyQrRequest {
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) private BigDecimal amount;
        @Size(max = 255) private String note;
    }

    @Getter @Setter @NoArgsConstructor
    public static class MyConfirmRequest {
        @NotNull private UUID paymentId;
        @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) private BigDecimal amount;
        @NotBlank @Size(max = 100) private String clientNonce;
    }

    @GetMapping("/balance")
    public AccountResponse balance(Authentication auth) {
        return accountService.getAccountByVpa(auth.getName());
    }

    @GetMapping("/transactions")
    public List<TransactionResponse> transactions(Authentication auth) {
        return transactionService.listTransactionsByVpa(auth.getName());
    }

    @GetMapping("/ledger")
    public List<LedgerEntryResponse> ledger(Authentication auth) {
        return transactionService.listLedgerByVpa(auth.getName());
    }

    @PostMapping("/payments/qr")
    public QrPaymentResponse createQr(Authentication auth, @Valid @RequestBody MyQrRequest r) {
        return paymentService.createQr(CreatePaymentQrRequest.builder()
                .receiverVpa(auth.getName()).amount(r.getAmount()).note(r.getNote()).build());
    }

    @PostMapping("/payments/confirm")
    public PaymentStatusResponse confirm(Authentication auth, @Valid @RequestBody MyConfirmRequest r) {
        return paymentService.confirmPayment(ConfirmPaymentRequest.builder()
                .paymentId(r.getPaymentId()).senderVpa(auth.getName())
                .amount(r.getAmount()).clientNonce(r.getClientNonce()).build());
    }
}
