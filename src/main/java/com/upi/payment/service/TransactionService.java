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
