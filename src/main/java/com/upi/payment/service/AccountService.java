package com.upi.payment.service;

import com.upi.payment.dto.response.AccountResponse;
import com.upi.payment.exception.ResourceNotFoundException;
import com.upi.payment.model.Account;
import com.upi.payment.model.enums.AccountStatus;
import com.upi.payment.repository.AccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final AccountRepository accountRepository;

    @Transactional(readOnly = true)
    public AccountResponse getAccountByVpa(String vpa) {
        return toResponse(getActiveAccountEntityByVpa(vpa));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listAccounts() {
        return accountRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Account getActiveAccountEntityByVpa(String vpa) {
        Account account = accountRepository.findByVpa(vpa)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found for VPA: " + vpa));
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new ResourceNotFoundException("Account is not active for VPA: " + vpa);
        }
        return account;
    }

    private AccountResponse toResponse(Account account) {
        return AccountResponse.builder()
                .id(account.getId())
                .vpa(account.getVpa())
                .holderName(account.getHolderName())
                .balance(account.getBalance())
                .currency(account.getCurrency())
                .status(account.getStatus())
                .build();
    }
}
