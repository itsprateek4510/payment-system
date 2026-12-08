package com.upi.payment.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class GoogleAuthRequest {
    @NotBlank(message = "idToken is required")
    private String idToken;
}
