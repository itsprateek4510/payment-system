package com.upi.payment.dto.response;

import com.upi.payment.model.enums.UploadResult;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BridgeIngestResponse {

    private String packetId;
    private String packetHash;
    private UploadResult result;
    private boolean duplicate;
    private String message;
    private UUID transactionId;
    private Instant settledAt;
}
