package com.tomato_dev.entities.dispatch.messaging;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tomato_dev.entities.dispatch.service.DispatchService;

@Component
@ConditionalOnProperty(name = "app.dispatch.messaging.enabled", havingValue = "true", matchIfMissing = true)
public class OfferExpirationScheduler {
    private final DispatchService dispatchService;

    public OfferExpirationScheduler(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @Scheduled(fixedDelayString = "${app.dispatch.expiration-poll-ms:1000}")
    public void expireOffers() {
        dispatchService.expireDueOffers();
    }
}
