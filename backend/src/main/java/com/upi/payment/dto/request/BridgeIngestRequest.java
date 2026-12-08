package com.upi.payment.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BridgeIngestRequest {

    @NotBlank(message = "packetId is required")
    @Size(max = 100, message = "packetId is too long")
    private String packetId;

    @Min(value = 0, message = "ttl must not be negative")
    private int ttl;

    @NotNull(message = "createdAt is required")
    private Long createdAt;

    @NotBlank(message = "ciphertext is required")
    private String ciphertext;

    @Size(max = 100, message = "bridgeNodeLabel is too long")
    private String bridgeNodeLabel;

    @Min(value = 0, message = "hopCount must not be negative")
    private Integer hopCount;
}
