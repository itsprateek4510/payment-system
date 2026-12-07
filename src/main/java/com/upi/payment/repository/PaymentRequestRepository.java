package com.upi.payment.repository;

import com.upi.payment.model.PaymentRequest;
import com.upi.payment.model.enums.PaymentRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRequestRepository extends JpaRepository<PaymentRequest, UUID> {

    Optional<PaymentRequest> findByQrPayload(String qrPayload);

    List<PaymentRequest> findByReceiverAccountIdOrderByCreatedAtDesc(UUID receiverAccountId);

    List<PaymentRequest> findByStatusAndExpiresAtBefore(PaymentRequestStatus status, Instant now);
}
