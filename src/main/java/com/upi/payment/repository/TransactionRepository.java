package com.upi.payment.repository;

import com.upi.payment.model.Transaction;
import com.upi.payment.model.enums.TransactionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    Optional<Transaction> findByPacketHash(String packetHash);

    List<Transaction> findBySenderAccountIdOrderBySettledAtDesc(UUID senderAccountId);

    List<Transaction> findByReceiverAccountIdOrderBySettledAtDesc(UUID receiverAccountId);

    List<Transaction> findByStatusOrderBySettledAtDesc(TransactionStatus status);

    List<Transaction> findTop20ByOrderBySettledAtDesc();

    List<Transaction> findBySenderAccountVpaOrReceiverAccountVpaOrderBySettledAtDesc(String senderVpa, String receiverVpa);
}



