package com.upi.payment.model;

import com.upi.payment.model.enums.DecryptStatus;
import com.upi.payment.model.enums.ValidationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "payment_packets",
        indexes = {
                @Index(name = "idx_payment_packets_received_at", columnList = "received_at"),
                @Index(name = "idx_payment_packets_sender_signed_at", columnList = "sender_vpa, signed_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentPacket {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "packet_hash", nullable = false, unique = true, length = 64)
    private String packetHash;

    @Column(name = "packet_id", length = 100)
    private String packetId;

    @Column(name = "ciphertext", columnDefinition = "TEXT")
    private String ciphertext;

    @Column(name = "sender_vpa", length = 100)
    private String senderVpa;

    @Column(name = "receiver_vpa", length = 100)
    private String receiverVpa;

    @Column(name = "amount", precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "nonce", length = 100)
    private String nonce;

    @Column(name = "signed_at")
    private Instant signedAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "decrypt_status", nullable = false, length = 20)
    private DecryptStatus decryptStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, length = 30)
    private ValidationStatus validationStatus;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;
}
