package com.upi.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class RegisterDeviceRequest {
    @NotBlank(message = "deviceLabel is required")
    @Size(max = 100)
    private String deviceLabel;

    @Size(max = 100)
    private String ownerVpa; // optional, demo identity binding

    @Size(max = 10000)
    private String publicKey; // optional, for future signing
}
