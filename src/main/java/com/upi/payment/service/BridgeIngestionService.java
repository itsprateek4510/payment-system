package com.upi.payment.service;

import com.upi.payment.dto.request.BridgeIngestRequest;
import com.upi.payment.dto.request.PaymentInstructionPayload;
import com.upi.payment.dto.response.BridgeIngestResponse;
import com.upi.payment.exception.ResourceNotFoundException;
import com.upi.payment.model.Account;
import com.upi.payment.model.BridgeUpload;
import com.upi.payment.model.PaymentPacket;
import com.upi.payment.model.Transaction;
import com.upi.payment.model.enums.DecryptStatus;
import com.upi.payment.model.enums.TransactionStatus;
import com.upi.payment.model.enums.UploadResult;
import com.upi.payment.model.enums.ValidationStatus;
import com.upi.payment.repository.BridgeUploadRepository;
import com.upi.payment.repository.PaymentPacketRepository;
import com.upi.payment.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class BridgeIngestionService {

    private final CryptoService cryptoService;
    private final IdempotencyService idempotencyService;
    private final AccountService accountService;
    private final SettlementService settlementService;
    private final PaymentPacketRepository paymentPacketRepository;
    private final BridgeUploadRepository bridgeUploadRepository;
    private final TransactionRepository transactionRepository;

    @Value("${upi.mesh.packet-max-age-seconds:86400}")
    private long maxAgeSeconds;

    public BridgeIngestResponse ingest(BridgeIngestRequest request, String bridgeNodeId, Integer headerHopCount) {
        String packetHash = cryptoService.hashCiphertext(request.getCiphertext());
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(maxAgeSeconds);
        Integer hopCount = request.getHopCount() != null ? request.getHopCount() : headerHopCount;

        // Fast path: if already settled/known, drop duplicate.
        var existingTx = transactionRepository.findByPacketHash(packetHash).orElse(null);
        if (existingTx != null) {
            saveBridgeUpload(packetHash, request, bridgeNodeId, hopCount, now, UploadResult.DUPLICATE_DROPPED, "Duplicate packet hash");
            return BridgeIngestResponse.builder()
                    .packetId(request.getPacketId())
                    .packetHash(packetHash)
                    .result(UploadResult.DUPLICATE_DROPPED)
                    .duplicate(true)
                    .message("Duplicate packet dropped; already claimed/settled")
                    .transactionId(existingTx.getId())
                    .settledAt(existingTx.getSettledAt())
                    .build();
        }

        boolean claimed;
        try {
            claimed = idempotencyService.claim(packetHash, bridgeNodeId, expiresAt);
        } catch (Exception e) {
            // Concurrent claim race: treat as duplicate (idempotent by packet hash).
            claimed = false;
        }
        if (!claimed) {
            saveBridgeUpload(packetHash, request, bridgeNodeId, hopCount, now, UploadResult.DUPLICATE_DROPPED, "Duplicate packet hash");
            Transaction existing = transactionRepository.findByPacketHash(packetHash).orElse(null);
            return BridgeIngestResponse.builder()
                    .packetId(request.getPacketId())
                    .packetHash(packetHash)
                    .result(UploadResult.DUPLICATE_DROPPED)
                    .duplicate(true)
                    .message("Duplicate packet dropped; already claimed/settled")
                    .transactionId(existing != null ? existing.getId() : null)
                    .settledAt(existing != null ? existing.getSettledAt() : null)
                    .build();
        }

        PaymentPacket packet;
        try {
            packet = PaymentPacket.builder()
                    .packetHash(packetHash)
                    .packetId(request.getPacketId())
                    .ciphertext(request.getCiphertext())
                    .receivedAt(now)
                    .expiresAt(expiresAt)
                    .decryptStatus(DecryptStatus.PENDING)
                    .validationStatus(ValidationStatus.PENDING)
                    .build();
            packet = paymentPacketRepository.save(packet);
        } catch (Exception e) {
            // Unique packet_hash race: another request is processing/processed it.
            idempotencyService.markFailed(packetHash);
            Transaction existing = transactionRepository.findByPacketHash(packetHash).orElse(null);
            saveBridgeUpload(packetHash, request, bridgeNodeId, hopCount, now, UploadResult.DUPLICATE_DROPPED, "Duplicate packet hash");
            return BridgeIngestResponse.builder()
                    .packetId(request.getPacketId())
                    .packetHash(packetHash)
                    .result(UploadResult.DUPLICATE_DROPPED)
                    .duplicate(true)
                    .message("Duplicate packet dropped; already claimed/settled")
                    .transactionId(existing != null ? existing.getId() : null)
                    .settledAt(existing != null ? existing.getSettledAt() : null)
                    .build();
        }

        try {
            PaymentInstructionPayload payload = cryptoService.decrypt(request.getCiphertext());
            packet.setDecryptStatus(DecryptStatus.DECRYPTED);
            packet.setSenderVpa(payload.getSenderVpa());
            packet.setReceiverVpa(payload.getReceiverVpa());
            packet.setAmount(payload.getAmount());
            packet.setNonce(payload.getNonce());
            packet.setSignedAt(payload.getSignedAt() != null ? Instant.ofEpochMilli(payload.getSignedAt()) : null);

            validatePayload(payload, now);

            Account sender = accountService.getActiveAccountEntityByVpa(payload.getSenderVpa());
            Account receiver = accountService.getActiveAccountEntityByVpa(payload.getReceiverVpa());

            Transaction tx = settlementService.settle(
                    sender,
                    receiver,
                    payload.getAmount(),
                    receiver.getCurrency(),
                    packetHash,
                    packet.getSignedAt()
            );

            packet.setValidationStatus(ValidationStatus.VALID);
            paymentPacketRepository.save(packet);
            idempotencyService.markSettled(packetHash);
            saveBridgeUpload(packetHash, request, bridgeNodeId, hopCount, now, UploadResult.SETTLED, null);

            return BridgeIngestResponse.builder()
                    .packetId(request.getPacketId())
                    .packetHash(packetHash)
                    .result(UploadResult.SETTLED)
                    .duplicate(false)
                    .message("Payment settled")
                    .transactionId(tx.getId())
                    .settledAt(tx.getSettledAt())
                    .build();
        } catch (Exception e) {
            String reason = e.getMessage() != null ? e.getMessage() : "Processing failed";
            UploadResult result = resolveFailureResult(e);
            packet.setDecryptStatus(reason.toLowerCase().contains("decrypt") || reason.toLowerCase().contains("cipher")
                    ? DecryptStatus.FAILED : packet.getDecryptStatus());
            packet.setValidationStatus(result == UploadResult.REJECTED ? ValidationStatus.INVALID : ValidationStatus.INVALID);
            packet.setFailureReason(truncate(reason));
            paymentPacketRepository.save(packet);
            idempotencyService.markFailed(packetHash);
            saveBridgeUpload(packetHash, request, bridgeNodeId, hopCount, now, result, truncate(reason));

            return BridgeIngestResponse.builder()
                    .packetId(request.getPacketId())
                    .packetHash(packetHash)
                    .result(result)
                    .duplicate(false)
                    .message(reason)
                    .build();
        }
    }

    private void validatePayload(PaymentInstructionPayload payload, Instant now) {
        if (payload.getSignedAt() == null) {
            throw new IllegalArgumentException("signedAt is required");
        }
        long ageSeconds = (now.toEpochMilli() - payload.getSignedAt()) / 1000;
        if (ageSeconds > maxAgeSeconds) {
            throw new IllegalArgumentException("stale_packet");
        }
        if (ageSeconds < -300) {
            throw new IllegalArgumentException("future_dated");
        }
        if (payload.getSenderVpa() == null || payload.getReceiverVpa() == null) {
            throw new IllegalArgumentException("senderVpa and receiverVpa are required");
        }
    }

    private UploadResult resolveFailureResult(Exception e) {
        if (e instanceof ResourceNotFoundException) {
            return UploadResult.REJECTED;
        }
        String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        if (msg.contains("insufficient") || msg.contains("balance")) {
            return UploadResult.REJECTED;
        }
        return UploadResult.INVALID;
    }

    private void saveBridgeUpload(String packetHash, BridgeIngestRequest request, String bridgeNodeId,
                                  Integer hopCount, Instant now, UploadResult result, String errorReason) {
        BridgeUpload upload = BridgeUpload.builder()
                .packetHash(packetHash)
                .bridgeNodeLabel(request.getBridgeNodeLabel() != null ? request.getBridgeNodeLabel() : bridgeNodeId)
                .hopCount(hopCount)
                .receivedAt(now)
                .result(result)
                .errorReason(errorReason)
                .build();
        bridgeUploadRepository.save(upload);
    }

    private String truncate(String value) {
        if (value == null) return null;
        return value.length() > 255 ? value.substring(0, 255) : value;
    }
}
