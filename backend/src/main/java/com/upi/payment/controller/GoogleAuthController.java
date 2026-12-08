package com.upi.payment.controller;

import com.upi.payment.dto.auth.AuthResponse;
import com.upi.payment.dto.auth.GoogleAuthRequest;
import com.upi.payment.service.GoogleAuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/auth")
@RequiredArgsConstructor
public class GoogleAuthController {
    private final GoogleAuthService googleAuthService;

    @PostMapping("/google")
    public AuthResponse google(@Valid @RequestBody GoogleAuthRequest request) {
        return googleAuthService.signIn(request.getIdToken());
    }
}
