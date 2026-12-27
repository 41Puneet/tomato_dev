package com.tomato_dev.entities.payment.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

import com.tomato_dev.entities.common.exception.BusinessException;

class PaymentSignatureServiceTest {
    private static final String SECRET = "whsec_aiopen_r2_test";
    private final PaymentSignatureService service = new PaymentSignatureService(SECRET, 300);

    @Test
    void acceptsValidSignature() throws Exception {
        String body = "{\"id\":\"evt_1\",\"type\":\"payment.succeeded\"}";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        assertDoesNotThrow(() -> service.verify(signature(timestamp, body), body));
    }

    @Test
    void rejectsMissingMalformedInvalidAndExpiredSignatures() throws Exception {
        String body = "{}";
        assertThrows(BusinessException.class, () -> service.verify(null, body));
        assertThrows(BusinessException.class, () -> service.verify("bad", body));
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        assertThrows(BusinessException.class, () -> service.verify("t=" + timestamp + ",v1=" + "0".repeat(64), body));
        String expired = Long.toString(Instant.now().minusSeconds(301).getEpochSecond());
        assertThrows(BusinessException.class, () -> service.verify(signature(expired, body), body));
    }

    private String signature(String timestamp, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }
}
