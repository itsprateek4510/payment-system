package com.upi.payment.dto.auth;

import java.math.BigDecimal;
import lombok.*;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AuthResponse {
    private String token;
    private String vpa;
    private String holderName;
    private String email;
    private BigDecimal balance;
    private String currency;
}
