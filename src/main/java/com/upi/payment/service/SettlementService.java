package com.upi.payment.service;

import com.upi.payment.exception.BadRequestException;
import com.upi.payment.exception.InsufficientBalanceException;
import com.upi.payment.model.Account;
import com.upi.payment.model.LedgerEntry;
import com.upi.payment.model.Transaction;
import com.upi.payment.model.enums.LedgerDirection;
import com.upi.payment.model.enums.TransactionStatus;
import com.upi.payment.repository.AccountRepository;
import com.upi.payment.repository.LedgerEntryRepository;
import com.upi.payment.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;

@Service
@RequiredArgsConstructor
public class SettlementService {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional
    public Transaction settle(Account sender, Account receiver, BigDecimal amount, String currency,
                              String packetHash, Instant signedAt) {
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("Amount must be greater than 0");
        }
        if (sender.getId().equals(receiver.getId())) {
            throw new BadRequestException("Sender and receiver cannot be the same account");
        }
        if (sender.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Insufficient balance in sender account");
        }

        sender.setBalance(sender.getBalance().subtract(amount));
        receiver.setBalance(receiver.getBalance().add(amount));
        accountRepository.save(sender);
        accountRepository.save(receiver);

        Instant now = Instant.now();
        Transaction tx = Transaction.builder()
                .packetHash(packetHash)
                .senderAccount(sender)
                .receiverAccount(receiver)
                .amount(amount)
                .currency(currency)
                .status(TransactionStatus.SETTLED)
                .signedAt(signedAt != null ? signedAt : now)
                .settledAt(now)
                .createdAt(now)
                .build();
        Transaction savedTx = transactionRepository.save(tx);

        LedgerEntry debit = LedgerEntry.builder()
                .transaction(savedTx)
                .account(sender)
                .direction(LedgerDirection.DEBIT)
                .amount(amount)
                .balanceAfter(sender.getBalance())
                .createdAt(now)
                .build();

        LedgerEntry credit = LedgerEntry.builder()
                .transaction(savedTx)
                .account(receiver)
                .direction(LedgerDirection.CREDIT)
                .amount(amount)
                .balanceAfter(receiver.getBalance())
                .createdAt(now)
                .build();

        ledgerEntryRepository.save(debit);
        ledgerEntryRepository.save(credit);

        return savedTx;
    }
}
