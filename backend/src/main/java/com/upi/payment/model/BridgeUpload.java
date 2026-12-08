package com.upi.payment.model;

import com.upi.payment.model.enums.UploadResult;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "bridge_uploads",
        indexes = {
                @Index(name = "idx_bridge_uploads_packet_hash_received_at", columnList = "packet_hash, received_at"),
                @Index(name = "idx_bridge_uploads_bridge_device_received_at", columnList = "bridge_device_id, received_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BridgeUpload {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "packet_hash", nullable = false, length = 64)
    private String packetHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bridge_device_id")
    private Device bridgeDevice;

    @Column(name = "bridge_node_label", length = 100)
    private String bridgeNodeLabel;

    @Column(name = "hop_count")
    private Integer hopCount;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "result", nullable = false, length = 30)
    private UploadResult result;

    @Column(name = "error_reason", length = 255)
    private String errorReason;

    @Column(name = "request_meta", columnDefinition = "TEXT")
    private String requestMeta;
}





