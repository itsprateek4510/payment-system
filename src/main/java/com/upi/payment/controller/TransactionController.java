package com.upi.payment.controller;

import com.upi.payment.dto.response.TransactionResponse;
import com.upi.payment.service.TransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @GetMapping
    public List<TransactionResponse> listRecentTransactions() {
        return transactionService.listRecentTransactions();
    }

    @GetMapping("/account/{vpa}")
    public List<TransactionResponse> listTransactionsByVpa(@PathVariable String vpa) {
        return transactionService.listTransactionsByVpa(vpa);
    }
}
