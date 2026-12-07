package com.upi.payment.dto.response;

import com.upi.payment.model.enums.AccountStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountResponse {

    private UUID id;
    private String vpa;
    private String holderName;
    private BigDecimal balance;
    private String currency;
    private AccountStatus status;
}
