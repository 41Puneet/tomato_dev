package com.tomato_dev.entities.dispatch.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato_dev.entities.common.dto.ApiResponse;
import com.tomato_dev.entities.dispatch.dto.RiderOffersResponse;
import com.tomato_dev.entities.dispatch.service.DispatchService;

@RestController
@RequestMapping("/api/riders")
public class RiderOffersController {
    private final DispatchService dispatchService;

    public RiderOffersController(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @GetMapping("/{id}/offers")
    public ResponseEntity<RiderOffersResponse> getOffers(@PathVariable UUID id) {
        return ResponseEntity.ok(dispatchService.getOffers(id));
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    public ResponseEntity<ApiResponse<Void>> accept(
            @PathVariable UUID id, @PathVariable UUID offerId) {
        dispatchService.acceptOffer(id, offerId);
        return ResponseEntity.ok(ApiResponse.success("Offer accepted", null));
    }
}
