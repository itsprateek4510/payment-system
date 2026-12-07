package com.upi.payment;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.upi.payment.dto.request.PaymentInstructionPayload;
import com.upi.payment.service.CryptoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired CryptoService cryptoService;

    @Test
    void qrCreateConfirmAndStatusFlow() throws Exception {
        // create QR
        String createBody = """
                {"receiverVpa":"bob@demo","amount":100.00,"note":"test"}
                """;
        String basic = "Basic " + Base64.getEncoder().encodeToString("demo:demo123".getBytes(StandardCharsets.UTF_8));
        MvcResult createRes = mockMvc.perform(post("/api/admin/payments/qr")
                        .header("Authorization", basic)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode qr = objectMapper.readTree(createRes.getResponse().getContentAsString());
        UUID paymentId = UUID.fromString(qr.get("paymentId").asText());
        assertThat(qr.get("qrPayload").asText()).contains("/#/pay/");

        // confirm payment
        String confirmBody = """
                {"paymentId":"%s","senderVpa":"alice@demo","amount":100.00,"clientNonce":"nonce-1"}
                """.formatted(paymentId);
        MvcResult confirmRes = mockMvc.perform(post("/api/public/payments/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode settled = objectMapper.readTree(confirmRes.getResponse().getContentAsString());
        assertThat(settled.get("message").asText()).isEqualTo("Payment settled");
        assertThat(settled.get("status").asText()).isEqualTo("SETTLED");

        // duplicate confirm returns already settled (same payment)
        mockMvc.perform(post("/api/public/payments/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody))
                .andExpect(status().isOk());

        // status
        MvcResult statusRes = mockMvc.perform(get("/api/public/payments/{id}", paymentId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode status = objectMapper.readTree(statusRes.getResponse().getContentAsString());
        assertThat(status.get("message").asText()).isEqualTo("Payment settled");
    }

    @Test
    void bridgeIngestSettlesOnceAndDropsDuplicate() throws Exception {
        PaymentInstructionPayload payload = PaymentInstructionPayload.builder()
                .senderVpa("alice@demo")
                .receiverVpa("bob@demo")
                .amount(new BigDecimal("50.00"))
                .nonce("mesh-nonce-1")
                .signedAt(System.currentTimeMillis())
                .build();
        String ciphertext = cryptoService.encrypt(payload, cryptoService.getPublicKey());

        String body = """
                {"packetId":"pkt-1","ciphertext":"%s","ttl":5,"createdAt":%d,"hopCount":2,"bridgeNodeLabel":"bridge-A"}
                """.formatted(ciphertext, System.currentTimeMillis());

        MvcResult first = mockMvc.perform(post("/api/public/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode firstJson = objectMapper.readTree(first.getResponse().getContentAsString());
        assertThat(firstJson.get("result").asText()).isEqualTo("SETTLED");
        assertThat(firstJson.get("duplicate").asBoolean()).isFalse();

        MvcResult second = mockMvc.perform(post("/api/public/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode secondJson = objectMapper.readTree(second.getResponse().getContentAsString());
        assertThat(secondJson.get("result").asText()).isEqualTo("DUPLICATE_DROPPED");
        assertThat(secondJson.get("duplicate").asBoolean()).isTrue();
    }

    @Test
    void bridgeIngestRejectsStalePacket() throws Exception {
        PaymentInstructionPayload payload = PaymentInstructionPayload.builder()
                .senderVpa("alice@demo").receiverVpa("bob@demo")
                .amount(new BigDecimal("10.00")).nonce("n-stale")
                .signedAt(System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000)
                .build();
        String ciphertext = cryptoService.encrypt(payload, cryptoService.getPublicKey());
        String body = """
                {"packetId":"pkt-stale","ciphertext":"%s","ttl":5,"createdAt":%d}
                """.formatted(ciphertext, System.currentTimeMillis());

        MvcResult res = mockMvc.perform(post("/api/public/bridge/ingest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        assertThat(json.get("result").asText()).isEqualTo("INVALID");
        assertThat(json.get("message").asText()).contains("stale_packet");
    }
}
