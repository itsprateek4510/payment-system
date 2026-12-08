package com.upi.payment.service;

/** Verifies a Google ID token and returns its identity. Swappable so tests need no network. */
public interface GoogleTokenVerifier {
    record GoogleIdentity(String sub, String email, String name) {}

    /** @throws com.upi.payment.exception.BadRequestException when the token is invalid. */
    GoogleIdentity verify(String idToken);
}
