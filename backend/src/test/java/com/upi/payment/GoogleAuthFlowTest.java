package com.upi.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.upi.payment.exception.BadRequestException;
import com.upi.payment.service.GoogleTokenVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GoogleAuthFlowTest.Fake.class)
class GoogleAuthFlowTest {
    @TestConfiguration
    static class Fake {
        @Bean @Primary
        GoogleTokenVerifier fakeVerifier() {
            return t -> {
                if (t.startsWith("good-")) {
                    String who = t.substring(5);
                    return new GoogleTokenVerifier.GoogleIdentity("sub-" + who, who + "@example.com", "Name " + who);
                }
                throw new BadRequestException("Invalid Google ID token");
            };
        }
    }

    @Autowired MockMvc mvc;
    final JsonMapper json = JsonMapper.builder().build();

    String signIn(String who) throws Exception {
        return mvc.perform(post("/api/public/auth/google").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"idToken\":\"good-" + who + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void signInCreatesWalletAndIsIdempotent() throws Exception {
        var a = json.readTree(signIn("carol"));
        var b = json.readTree(signIn("carol"));
        assertEquals("carol@meshpay", a.get("vpa").asString());
        assertEquals(a.get("vpa").asString(), b.get("vpa").asString());
        assertEquals(10000.0, a.get("balance").asDouble());
    }

    @Test
    void badTokenRejectedAndMeRequiresJwt() throws Exception {
        mvc.perform(post("/api/public/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"idToken\":\"nope\"}")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/me/balance")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/balance").header("Authorization", "Bearer garbage")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminStillBasicAuthAndJwtDoesNotOpenAdmin() throws Exception {
        String token = json.readTree(signIn("dave")).get("token").asString();
        mvc.perform(get("/api/admin/accounts")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/accounts").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/accounts").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic("demo", "demo123")))
                .andExpect(status().isOk());
    }

    @Test
    void qrAndConfirmBoundToJwtAndMovesMoney() throws Exception {
        String ta = json.readTree(signIn("erin")).get("token").asString();
        String tb = json.readTree(signIn("frank")).get("token").asString();
        String qr = mvc.perform(post("/api/me/payments/qr").header("Authorization", "Bearer " + ta)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":125.50,\"note\":\"lunch\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var q = json.readTree(qr);
        assertEquals("erin@meshpay", q.get("receiverVpa").asString());
        String id = q.get("paymentId").asString();
        String conf = "{\"paymentId\":\"" + id + "\",\"amount\":125.50,\"clientNonce\":\"n1\"}";
        mvc.perform(post("/api/me/payments/confirm").header("Authorization", "Bearer " + tb)
                .contentType(MediaType.APPLICATION_JSON).content(conf)).andExpect(status().isOk())
                .andExpect(jsonPath("$.requestStatus").value("SETTLED"))
                .andExpect(jsonPath("$.senderVpa").value("frank@meshpay"));
        mvc.perform(get("/api/me/balance").header("Authorization", "Bearer " + tb))
                .andExpect(jsonPath("$.balance").value(9874.5));
        mvc.perform(get("/api/me/balance").header("Authorization", "Bearer " + ta))
                .andExpect(jsonPath("$.balance").value(10125.5));
        mvc.perform(get("/api/me/ledger").header("Authorization", "Bearer " + ta))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].direction").value("CREDIT"));
        mvc.perform(get("/api/me/transactions").header("Authorization", "Bearer " + tb))
                .andExpect(jsonPath("$[0].amount").value(125.5));
        mvc.perform(get("/api/public/payments/" + id)).andExpect(jsonPath("$.receiverName").value("Name erin"));
    }
}
