package com.upi.payment.repository;

import com.upi.payment.model.BridgeUpload;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BridgeUploadRepository extends JpaRepository<BridgeUpload, UUID> {

    List<BridgeUpload> findByPacketHashOrderByReceivedAtDesc(String packetHash);

    List<BridgeUpload> findByBridgeDeviceIdOrderByReceivedAtDesc(UUID bridgeDeviceId);
}
