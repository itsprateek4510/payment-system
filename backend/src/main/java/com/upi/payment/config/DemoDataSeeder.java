package com.upi.payment.config;

import com.upi.payment.model.Account;
import com.upi.payment.model.User;
import com.upi.payment.model.enums.AccountStatus;
import com.upi.payment.model.enums.UserStatus;
import com.upi.payment.repository.AccountRepository;
import com.upi.payment.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Instant;

@Configuration
@RequiredArgsConstructor
public class DemoDataSeeder {

    @Bean
    CommandLineRunner seedDemoData(UserRepository userRepository, AccountRepository accountRepository) {
        return args -> {
            if (accountRepository.count() > 0) {
                return;
            }

            Instant now = Instant.now();

            User alice = userRepository.save(User.builder()
                    .displayName("Alice")
                    .phone("9000000001")
                    .status(UserStatus.ACTIVE)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());

            User bob = userRepository.save(User.builder()
                    .displayName("Bob")
                    .phone("9000000002")
                    .status(UserStatus.ACTIVE)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());

            accountRepository.save(Account.builder()
                    .user(alice)
                    .vpa("alice@demo")
                    .holderName("Alice")
                    .balance(new BigDecimal("10000.00"))
                    .currency("INR")
                    .status(AccountStatus.ACTIVE)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());

            accountRepository.save(Account.builder()
                    .user(bob)
                    .vpa("bob@demo")
                    .holderName("Bob")
                    .balance(new BigDecimal("5000.00"))
                    .currency("INR")
                    .status(AccountStatus.ACTIVE)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
        };
    }
}
