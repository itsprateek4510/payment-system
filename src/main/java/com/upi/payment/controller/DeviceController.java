package com.upi.payment.controller;

import com.upi.payment.dto.request.RegisterDeviceRequest;
import com.upi.payment.dto.response.DeviceRegistrationResponse;
import com.upi.payment.exception.ResourceNotFoundException;
import com.upi.payment.model.Account;
import com.upi.payment.model.Device;
import com.upi.payment.repository.AccountRepository;
import com.upi.payment.repository.DeviceRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceRepository deviceRepository;
    private final AccountRepository accountRepository;

    /**
     * Minimal device registration for Android mesh nodes.
     * Demo identity is bound via ownerVpa (must exist) when provided.
     */
    @PostMapping("/public/devices/register")
    public DeviceRegistrationResponse register(@Valid @RequestBody RegisterDeviceRequest request) {
        Account account = null;
        if (request.getOwnerVpa() != null && !request.getOwnerVpa().isBlank()) {
            account = accountRepository.findByVpa(request.getOwnerVpa().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Account not found for VPA: " + request.getOwnerVpa()));
        }
        Device device = Device.builder()
                .deviceLabel(request.getDeviceLabel().trim())
                .user(account != null ? account.getUser() : null)
                .publicKey(request.getPublicKey())
                .bridgeEnabled(true)
                .createdAt(Instant.now())
                .lastSeenAt(Instant.now())
                .build();
        device = deviceRepository.save(device);
        return DeviceRegistrationResponse.builder()
                .deviceId(device.getId())
                .deviceLabel(device.getDeviceLabel())
                .ownerVpa(request.getOwnerVpa())
                .bridgeEnabled(device.isBridgeEnabled())
                .build();
    }

    @PostMapping("/public/devices/{deviceId}/heartbeat")
    public DeviceRegistrationResponse heartbeat(@PathVariable UUID deviceId) {
        Device device = deviceRepository.findById(deviceId).orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        device.setLastSeenAt(Instant.now());
        device = deviceRepository.save(device);
        return DeviceRegistrationResponse.builder()
                .deviceId(device.getId())
                .deviceLabel(device.getDeviceLabel())
                .ownerVpa(null)
                .bridgeEnabled(device.isBridgeEnabled())
                .build();
    }
}
