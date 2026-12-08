package com.upi.payment.service;

import com.upi.payment.model.IdempotencyKey;
import com.upi.payment.model.enums.IdempotencyState;
import com.upi.payment.repository.IdempotencyKeyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyKeyRepository idempotencyKeyRepository;

    /**
     * Claims a key for processing. Returns true only for the first claimant.
     * Uses the DB unique/primary key constraint to stay safe under concurrent requests.
     */
    @Transactional(noRollbackFor = DataIntegrityViolationException.class)
    public boolean claim(String keyHash, String owner, Instant expiresAt) {
        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByKeyHash(keyHash);
        if (existing.isPresent()) {
            IdempotencyKey key = existing.get();
            if (key.getState() == IdempotencyState.CLAIMED || key.getState() == IdempotencyState.SETTLED) {
                return false;
            }
            if (key.getState() == IdempotencyState.FAILED || key.getState() == IdempotencyState.REJECTED) {
                // Allow a retry for a previously failed/rejected attempt.
                int reclaimed = idempotencyKeyRepository.reclaimForRetry(
                        keyHash, owner, Instant.now(), expiresAt);
                return reclaimed == 1;
            }
            // Unknown state: be safe and block.
            return false;
        }

        IdempotencyKey key = IdempotencyKey.builder()
                .keyHash(keyHash)
                .owner(owner)
                .state(IdempotencyState.CLAIMED)
                .createdAt(Instant.now())
                .expiresAt(expiresAt)
                .build();

        try {
            idempotencyKeyRepository.saveAndFlush(key);
            return true;
        } catch (DataIntegrityViolationException e) {
            // Another request claimed the same key first (unique/PK constraint race).
            return false;
        }
    }

    @Transactional
    public void markSettled(String keyHash) {
        idempotencyKeyRepository.findByKeyHash(keyHash).ifPresent(key -> {
            key.setState(IdempotencyState.SETTLED);
            idempotencyKeyRepository.save(key);
        });
    }

    @Transactional
    public void markFailed(String keyHash) {
        idempotencyKeyRepository.findByKeyHash(keyHash).ifPresent(key -> {
            key.setState(IdempotencyState.FAILED);
            idempotencyKeyRepository.save(key);
        });
    }

    @Transactional
    public void markRejected(String keyHash) {
        idempotencyKeyRepository.findByKeyHash(keyHash).ifPresent(key -> {
            key.setState(IdempotencyState.REJECTED);
            idempotencyKeyRepository.save(key);
        });
    }
}
