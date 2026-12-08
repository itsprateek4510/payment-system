package com.upi.payment.repository;

import com.upi.payment.model.User;
import com.upi.payment.model.enums.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByGoogleSub(String googleSub);

    Optional<User> findByPhone(String phone);

    boolean existsByPhone(String phone);

    List<User> findByStatusOrderByDisplayNameAsc(UserStatus status);
}
