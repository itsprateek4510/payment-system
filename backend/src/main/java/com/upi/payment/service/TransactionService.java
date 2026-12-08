package com.upi.payment.service;

import com.upi.payment.dto.response.TransactionResponse;
import com.upi.payment.model.Transaction;
import com.upi.payment.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TransactionService {

    private final TransactionRepository transactionRepository;

    @Transactional(readOnly = true)
    public List<TransactionResponse> listRecentTransactions() {
        return transactionRepository.findTop20ByOrderBySettledAtDesc().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> listTransactionsByVpa(String vpa) {
        return transactionRepository
                .findBySenderAccountVpaOrReceiverAccountVpaOrderBySettledAtDesc(vpa, vpa)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    private final com.upi.payment.repository.LedgerEntryRepository ledgerEntryRepository;

    @Transactional(readOnly = true)
    public List<com.upi.payment.dto.response.LedgerEntryResponse> listLedgerByVpa(String vpa) {
        return ledgerEntryRepository.findByAccountVpaOrderByCreatedAtDesc(vpa).stream()
                .map(l -> com.upi.payment.dto.response.LedgerEntryResponse.builder()
                        .id(l.getId()).transactionId(l.getTransaction().getId()).accountVpa(vpa)
                        .direction(l.getDirection().name()).amount(l.getAmount())
                        .balanceAfter(l.getBalanceAfter()).createdAt(l.getCreatedAt()).build())
                .toList();
    }

    private TransactionResponse toResponse(Transaction tx) {
        return TransactionResponse.builder()
                .id(tx.getId())
                .packetHash(tx.getPacketHash())
                .senderVpa(tx.getSenderAccount() != null ? tx.getSenderAccount().getVpa() : null)
                .receiverVpa(tx.getReceiverAccount() != null ? tx.getReceiverAccount().getVpa() : null)
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .status(tx.getStatus())
                .signedAt(tx.getSignedAt())
                .settledAt(tx.getSettledAt())
                .failureReason(tx.getFailureReason())
                .build();
    }
}
