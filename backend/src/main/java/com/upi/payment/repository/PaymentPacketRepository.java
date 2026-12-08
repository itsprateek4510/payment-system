package com.upi.payment.repository;

import com.upi.payment.model.PaymentPacket;
import com.upi.payment.model.enums.ValidationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentPacketRepository extends JpaRepository<PaymentPacket, UUID> {

    Optional<PaymentPacket> findByPacketHash(String packetHash);

    boolean existsByPacketHash(String packetHash);

    Optional<PaymentPacket> findByPacketId(String packetId);

    List<PaymentPacket> findByValidationStatusOrderByReceivedAtDesc(ValidationStatus validationStatus);

    List<PaymentPacket> findTop20ByOrderByReceivedAtDesc();
}
