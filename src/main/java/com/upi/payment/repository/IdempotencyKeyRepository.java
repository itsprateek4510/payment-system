package com.upi.payment.repository;

import com.upi.payment.model.IdempotencyKey;
import com.upi.payment.model.enums.IdempotencyState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKey, String> {

    Optional<IdempotencyKey> findByKeyHash(String keyHash);

    boolean existsByKeyHash(String keyHash);

    List<IdempotencyKey> findByState(IdempotencyState state);

    long deleteByExpiresAtBefore(Instant cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update IdempotencyKey k
               set k.state = com.upi.payment.model.enums.IdempotencyState.CLAIMED,
                   k.owner = :owner,
                   k.createdAt = :createdAt,
                   k.expiresAt = :expiresAt
             where k.keyHash = :keyHash
               and (k.state = com.upi.payment.model.enums.IdempotencyState.FAILED
                    or k.state = com.upi.payment.model.enums.IdempotencyState.REJECTED)
            """)
    int reclaimForRetry(@Param("keyHash") String keyHash,
                        @Param("owner") String owner,
                        @Param("createdAt") Instant createdAt,
                        @Param("expiresAt") Instant expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO idempotency_keys (key_hash, owner, state, created_at, expires_at)
            SELECT :keyHash, :owner, :state, :createdAt, :expiresAt
            WHERE NOT EXISTS (SELECT 1 FROM idempotency_keys WHERE key_hash = :keyHash)
            """, nativeQuery = true)
    int insertIfAbsent(@Param("keyHash") String keyHash,
                       @Param("owner") String owner,
                       @Param("state") String state,
                       @Param("createdAt") Instant createdAt,
                       @Param("expiresAt") Instant expiresAt);
}
