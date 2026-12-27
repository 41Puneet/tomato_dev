package com.tomato_dev.entities.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.tomato_dev.entities.common.exception.BusinessException;

@Service
public class PaymentSignatureService {
    private static final Pattern SIGNATURE = Pattern.compile("^t=(\\d+),v1=([0-9a-fA-F]{64})$");

    private final String secret;
    private final long toleranceSeconds;

    public PaymentSignatureService(
            @Value("${payment.webhook.secret:whsec_aiopen_r2_test}") String secret,
            @Value("${payment.webhook.tolerance-seconds:300}") long toleranceSeconds) {
        this.secret = secret;
        this.toleranceSeconds = toleranceSeconds;
    }

    public void verify(String header, String rawBody) {
        if (header == null || rawBody == null) {
            throw new BusinessException("Missing webhook signature");
        }
        Matcher matcher = SIGNATURE.matcher(header.trim());
        if (!matcher.matches()) {
            throw new BusinessException("Malformed webhook signature");
        }

        long timestamp;
        try {
            timestamp = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ex) {
            throw new BusinessException("Malformed webhook timestamp");
        }
        long age = Math.abs(Instant.now().getEpochSecond() - timestamp);
        if (age > toleranceSeconds) {
            throw new BusinessException("Webhook signature timestamp is outside the allowed tolerance");
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal((matcher.group(1) + "." + rawBody).getBytes(StandardCharsets.UTF_8));
            byte[] received = HexFormat.of().parseHex(matcher.group(2));
            if (!MessageDigest.isEqual(expected, received)) {
                throw new BusinessException("Invalid webhook signature");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException("Could not verify webhook signature");
        }
    }
}
