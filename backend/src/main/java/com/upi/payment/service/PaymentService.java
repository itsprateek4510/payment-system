package com.upi.payment.service;

import com.upi.payment.dto.request.ConfirmPaymentRequest;
import com.upi.payment.dto.request.CreatePaymentQrRequest;
import com.upi.payment.dto.response.PaymentStatusResponse;
import com.upi.payment.dto.response.QrPaymentResponse;
import com.upi.payment.exception.BadRequestException;
import com.upi.payment.exception.DuplicatePaymentException;
import com.upi.payment.exception.ResourceNotFoundException;
import com.upi.payment.model.Account;
import com.upi.payment.model.PaymentRequest;
import com.upi.payment.model.Transaction;
import com.upi.payment.model.enums.PaymentRequestStatus;
import com.upi.payment.repository.PaymentRequestRepository;
import com.upi.payment.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRequestRepository paymentRequestRepository;
    private final TransactionRepository transactionRepository;
    private final AccountService accountService;
    private final SettlementService settlementService;
    private final IdempotencyService idempotencyService;
    private final CryptoService cryptoService;

    @org.springframework.beans.factory.annotation.Value("${app.public-base-url:http://localhost:8080}")
    private String publicBaseUrl;

    @Transactional
    public QrPaymentResponse createQr(CreatePaymentQrRequest request) {
        Account receiver = accountService.getActiveAccountEntityByVpa(request.getReceiverVpa());
        Instant now = Instant.now();
        Instant expiresAt = now.plus(15, ChronoUnit.MINUTES);
        UUID paymentId = UUID.randomUUID();

        String base = publicBaseUrl.endsWith("/") ? publicBaseUrl.substring(0, publicBaseUrl.length() - 1) : publicBaseUrl;
        // Hash route so the QR deep-link works when frontend is served as static SPA.
        String qrPayload = base + "/#/pay/" + paymentId;

        PaymentRequest paymentRequest = PaymentRequest.builder()
                .id(paymentId)
                .receiverAccount(receiver)
                .amount(request.getAmount())
                .currency(receiver.getCurrency())
                .note(request.getNote())
                .status(PaymentRequestStatus.PENDING)
                .qrPayload(qrPayload)
                .createdAt(now)
                .expiresAt(expiresAt)
                .build();

        paymentRequestRepository.save(paymentRequest);

        return QrPaymentResponse.builder()
                .paymentId(paymentId)
                .receiverVpa(receiver.getVpa())
                .receiverName(receiver.getHolderName())
                .amount(request.getAmount())
                .currency(receiver.getCurrency())
                .note(request.getNote())
                .qrPayload(qrPayload)
                .expiresAt(expiresAt)
                .build();
    }

    @Transactional(noRollbackFor = {DuplicatePaymentException.class, BadRequestException.class})
    public PaymentStatusResponse confirmPayment(ConfirmPaymentRequest request) {
        return enrich(confirmPaymentRaw(request), request.getPaymentId());
    }

    @Transactional(noRollbackFor = {DuplicatePaymentException.class, BadRequestException.class})
    public PaymentStatusResponse confirmPaymentRaw(ConfirmPaymentRequest request) {
        PaymentRequest paymentRequest = paymentRequestRepository.findById(request.getPaymentId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment request not found: " + request.getPaymentId()));

        if (paymentRequest.getStatus() == PaymentRequestStatus.SETTLED) {
            return toStatusResponse(paymentRequest, "Payment already settled");
        }
        if (paymentRequest.getStatus() == PaymentRequestStatus.CANCELLED) {
            throw new BadRequestException("Payment request is cancelled");
        }
        if (paymentRequest.getExpiresAt().isBefore(Instant.now())) {
            paymentRequest.setStatus(PaymentRequestStatus.EXPIRED);
            paymentRequestRepository.save(paymentRequest);
            throw new BadRequestException("Payment request has expired");
        }
        if (paymentRequest.getAmount().compareTo(request.getAmount()) != 0) {
            throw new BadRequestException("Amount does not match payment request");
        }

        // Key is per payment request (not per nonce) so two different nonces can't settle the same QR twice.
        String idempotencyKey = cryptoService.hashCiphertext("payment:" + paymentRequest.getId());
        boolean claimed = idempotencyService.claim(idempotencyKey, request.getSenderVpa(), Instant.now().plus(1, ChronoUnit.DAYS));
        if (!claimed) {
            PaymentRequest latest = paymentRequestRepository.findById(request.getPaymentId()).orElse(paymentRequest);
            if (latest.getStatus() == PaymentRequestStatus.SETTLED) {
                return toStatusResponse(latest, "Payment already settled");
            }
            throw new DuplicatePaymentException("Duplicate payment confirmation");
        }

        try {
            Account sender = accountService.getActiveAccountEntityByVpa(request.getSenderVpa());
            Account receiver = paymentRequest.getReceiverAccount();

            Transaction tx = settlementService.settle(
                    sender,
                    receiver,
                    paymentRequest.getAmount(),
                    paymentRequest.getCurrency(),
                    idempotencyKey,
                    Instant.now()
            );

            paymentRequest.setStatus(PaymentRequestStatus.SETTLED);
            paymentRequest.setSettledAt(tx.getSettledAt());
            paymentRequest.setSettledTransaction(tx);
            paymentRequestRepository.save(paymentRequest);
            idempotencyService.markSettled(idempotencyKey);

            return PaymentStatusResponse.builder()
                    .paymentId(paymentRequest.getId())
                    .packetHash(idempotencyKey)
                    .senderVpa(sender.getVpa())
                    .receiverVpa(receiver.getVpa())
                    .amount(tx.getAmount())
                    .currency(tx.getCurrency())
                    .status(tx.getStatus())
                    .message("Payment settled")
                    .settledAt(tx.getSettledAt())
                    .build();
        } catch (RuntimeException e) {
            try { idempotencyService.markFailed(idempotencyKey); } catch (Exception ignored) {}
            // Concurrent race may throw constraint/rollback; if already settled, report settled.
            PaymentRequest latest = paymentRequestRepository.findById(request.getPaymentId()).orElse(paymentRequest);
            if (latest.getStatus() == PaymentRequestStatus.SETTLED) {
                return toStatusResponse(latest, "Payment already settled");
            }
            Transaction existing = transactionRepository.findByPacketHash(idempotencyKey).orElse(null);
            if (existing != null) {
                return PaymentStatusResponse.builder()
                        .paymentId(paymentRequest.getId())
                        .packetHash(idempotencyKey)
                        .senderVpa(existing.getSenderAccount().getVpa())
                        .receiverVpa(existing.getReceiverAccount().getVpa())
                        .amount(existing.getAmount())
                        .currency(existing.getCurrency())
                        .status(existing.getStatus())
                        .message("Payment already settled")
                        .settledAt(existing.getSettledAt())
                        .build();
            }
            throw e;
        }
    }

    @Transactional
    public PaymentStatusResponse getPaymentStatus(UUID paymentId) {
        return enrich(getPaymentStatusRaw(paymentId), paymentId);
    }

    private PaymentStatusResponse enrich(PaymentStatusResponse r, UUID paymentId) {
        PaymentRequest pr = paymentRequestRepository.findById(paymentId).orElse(null);
        if (pr != null) {
            r.setRequestStatus(pr.getStatus().name());
            r.setReceiverName(pr.getReceiverAccount().getHolderName());
            r.setNote(pr.getNote());
            r.setExpiresAt(pr.getExpiresAt());
            r.setCreatedAt(pr.getCreatedAt());
        }
        return r;
    }

    @Transactional
    public PaymentStatusResponse getPaymentStatusRaw(UUID paymentId) {
        PaymentRequest paymentRequest = paymentRequestRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment request not found: " + paymentId));

        if (paymentRequest.getStatus() == PaymentRequestStatus.PENDING && paymentRequest.getExpiresAt().isBefore(Instant.now())) {
            paymentRequest.setStatus(PaymentRequestStatus.EXPIRED);
            paymentRequestRepository.save(paymentRequest);
            return PaymentStatusResponse.builder()
                    .paymentId(paymentRequest.getId())
                    .receiverVpa(paymentRequest.getReceiverAccount().getVpa())
                    .amount(paymentRequest.getAmount())
                    .currency(paymentRequest.getCurrency())
                    .message("Payment request expired")
                    .build();
        }

        String message = switch (paymentRequest.getStatus()) {
            case SETTLED -> "Payment settled";
            case PENDING -> "Payment pending";
            case EXPIRED -> "Payment request expired";
            case CANCELLED -> "Payment request cancelled";
        };
        return toStatusResponse(paymentRequest, message);
    }

    private PaymentStatusResponse toStatusResponse(PaymentRequest paymentRequest, String message) {
        Transaction tx = paymentRequest.getSettledTransaction();
        if (tx == null && paymentRequest.getStatus() == PaymentRequestStatus.SETTLED) {
            tx = transactionRepository.findByPacketHash(paymentRequest.getId().toString()).orElse(null);
        }
        return PaymentStatusResponse.builder()
                .paymentId(paymentRequest.getId())
                .packetHash(tx != null ? tx.getPacketHash() : null)
                .senderVpa(tx != null ? tx.getSenderAccount().getVpa() : null)
                .receiverVpa(paymentRequest.getReceiverAccount().getVpa())
                .amount(paymentRequest.getAmount())
                .currency(paymentRequest.getCurrency())
                .status(tx != null ? tx.getStatus() : null)
                .message(message)
                .settledAt(paymentRequest.getSettledAt())
                .build();
    }
}
