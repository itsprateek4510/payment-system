package com.upi.payment.controller;

import com.upi.payment.dto.request.BridgeIngestRequest;
import com.upi.payment.dto.response.BridgeIngestResponse;
import com.upi.payment.service.BridgeIngestionService;
import com.upi.payment.service.CryptoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BridgeIngestionController {

    private final BridgeIngestionService bridgeIngestionService;
    private final CryptoService cryptoService;

    @Value("${app.bridge.ingest-key:}")
    private String bridgeIngestKey;

    @PostMapping("/public/bridge/ingest")
    public BridgeIngestResponse ingest(
            @Valid @RequestBody BridgeIngestRequest request,
            @RequestHeader(value = "X-Bridge-Node-Id", required = false, defaultValue = "unknown") String bridgeNodeId,
            @RequestHeader(value = "X-Hop-Count", required = false) Integer hopCount,
            @RequestHeader(value = "X-Bridge-Key", required = false) String bridgeKey) {
        if (bridgeIngestKey != null && !bridgeIngestKey.isBlank()) {
            if (bridgeKey == null || !bridgeIngestKey.equals(bridgeKey)) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bridge key");
            }
        }
        return bridgeIngestionService.ingest(request, bridgeNodeId, hopCount);
    }

    @GetMapping("/public/server-key")
    public Map<String, String> serverKey() {
        return Map.of(
                "publicKey", cryptoService.getPublicKeyBase64(),
                "algorithm", "RSA-2048 / OAEP-SHA256",
                "hybridScheme", "RSA-OAEP encrypts an AES-256-GCM session key"
        );
    }

    @PostMapping("/admin/bridge/encrypt")
    public Map<String, String> encryptPayload(@Valid @RequestBody com.upi.payment.dto.request.PaymentInstructionPayload payload) throws Exception {
        String ciphertext = cryptoService.encrypt(payload, cryptoService.getPublicKey());
        return Map.of(
                "ciphertext", ciphertext,
                "packetHash", cryptoService.hashCiphertext(ciphertext)
        );
    }
}
