package com.upi.payment.service;

import com.upi.payment.exception.BadRequestException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Validates ID tokens via Google's tokeninfo endpoint (signature, expiry checked by Google). */
@Component
public class TokenInfoGoogleTokenVerifier implements GoogleTokenVerifier {
    private final String clientId;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper mapper = JsonMapper.builder().build();

    public TokenInfoGoogleTokenVerifier(@Value("${app.google.client-id:}") String clientId) {
        this.clientId = clientId == null ? "" : clientId.trim();
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/tokeninfo?id_token="
                    + URLEncoder.encode(idToken, StandardCharsets.UTF_8))).timeout(Duration.ofSeconds(8)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new BadRequestException("Invalid Google ID token");
            JsonNode n = mapper.readTree(res.body());
            String iss = n.path("iss").asString("");
            if (!iss.equals("accounts.google.com") && !iss.equals("https://accounts.google.com"))
                throw new BadRequestException("Invalid token issuer");
            if (!clientId.isEmpty() && !clientId.equals(n.path("aud").asString("")))
                throw new BadRequestException("Token audience mismatch");
            if (!"true".equalsIgnoreCase(n.path("email_verified").asString("")))
                throw new BadRequestException("Google email is not verified");
            String sub = n.path("sub").asString("");
            String email = n.path("email").asString("");
            if (sub.isEmpty() || email.isEmpty()) throw new BadRequestException("Token missing identity");
            return new GoogleIdentity(sub, email, n.path("name").asString(email));
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            throw new BadRequestException("Could not verify Google ID token");
        }
    }
}
