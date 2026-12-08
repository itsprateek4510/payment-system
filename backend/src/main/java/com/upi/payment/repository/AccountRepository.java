package com.upi.payment.repository;

import com.upi.payment.model.Account;
import com.upi.payment.model.enums.AccountStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByVpa(String vpa);

    boolean existsByVpa(String vpa);

    List<Account> findByUserId(UUID userId);

    List<Account> findByStatus(AccountStatus status);
}
