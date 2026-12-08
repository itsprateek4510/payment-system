package com.upi.payment.service;

import com.upi.payment.dto.auth.AuthResponse;
import com.upi.payment.exception.BadRequestException;
import com.upi.payment.model.Account;
import com.upi.payment.model.User;
import com.upi.payment.model.enums.AccountStatus;
import com.upi.payment.model.enums.UserStatus;
import com.upi.payment.repository.AccountRepository;
import com.upi.payment.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Google ID token -> user + wallet (created on first sign-in) -> backend JWT. */
@Service
@RequiredArgsConstructor
public class GoogleAuthService {
    private final GoogleTokenVerifier verifier;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final JwtService jwtService;

    @Value("${app.accounts.signup-balance:10000.00}")
    private BigDecimal signupBalance;

    @Transactional
    public AuthResponse signIn(String idToken) {
        GoogleTokenVerifier.GoogleIdentity id = verifier.verify(idToken);
        User user = userRepository.findByGoogleSub(id.sub()).orElse(null);
        Instant now = Instant.now();
        if (user == null) {
            user = userRepository.save(User.builder()
                    .googleSub(id.sub()).email(id.email().toLowerCase())
                    .displayName(truncate(id.name(), 100)).status(UserStatus.ACTIVE)
                    .createdAt(now).updatedAt(now).build());
            accountRepository.save(Account.builder().user(user).vpa(uniqueVpa(id.email()))
                    .holderName(user.getDisplayName()).balance(signupBalance).currency("INR")
                    .status(AccountStatus.ACTIVE).createdAt(now).updatedAt(now).build());
        }
        if (user.getStatus() != UserStatus.ACTIVE) throw new BadRequestException("User is blocked");
        List<Account> accounts = accountRepository.findByUserId(user.getId());
        if (accounts.isEmpty()) throw new BadRequestException("User has no wallet");
        Account a = accounts.get(0);
        return AuthResponse.builder().token(jwtService.issue(a.getVpa())).vpa(a.getVpa())
                .holderName(a.getHolderName()).email(user.getEmail()).balance(a.getBalance())
                .currency(a.getCurrency()).build();
    }

    private String uniqueVpa(String email) {
        String local = email.substring(0, email.indexOf('@')).toLowerCase().replaceAll("[^a-z0-9._-]", "");
        if (local.isEmpty()) local = "user";
        local = truncate(local, 40);
        String vpa = local + "@meshpay";
        int i = 2;
        while (accountRepository.existsByVpa(vpa)) vpa = local + i++ + "@meshpay";
        return vpa;
    }

    private static String truncate(String s, int n) { return s.length() <= n ? s : s.substring(0, n); }
}
