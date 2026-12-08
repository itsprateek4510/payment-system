package com.upi.payment.controller;

import com.upi.payment.dto.request.ConfirmPaymentRequest;
import com.upi.payment.dto.request.CreatePaymentQrRequest;
import com.upi.payment.dto.response.PaymentStatusResponse;
import com.upi.payment.dto.response.QrPaymentResponse;
import com.upi.payment.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/admin/payments/qr")
    public QrPaymentResponse createQr(@Valid @RequestBody CreatePaymentQrRequest request) {
        return paymentService.createQr(request);
    }

    @GetMapping("/public/payments/{paymentId}")
    public PaymentStatusResponse getPaymentStatus(@PathVariable UUID paymentId) {
        return paymentService.getPaymentStatus(paymentId);
    }

    @GetMapping("/admin/payments/{paymentId}")
    public PaymentStatusResponse getPaymentStatusAdmin(@PathVariable UUID paymentId) {
        return paymentService.getPaymentStatus(paymentId);
    }

    @PostMapping("/public/payments/confirm")
    public PaymentStatusResponse confirmPayment(@Valid @RequestBody ConfirmPaymentRequest request) {
        return paymentService.confirmPayment(request);
    }
}
