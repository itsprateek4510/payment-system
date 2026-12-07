package com.upi.payment.dto.response;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class DeviceRegistrationResponse {
    private UUID deviceId;
    private String deviceLabel;
    private String ownerVpa;
    private boolean bridgeEnabled;
}
