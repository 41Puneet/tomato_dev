package com.tomato_dev.entities.rider.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato_dev.entities.common.dto.ApiResponse;
import com.tomato_dev.entities.rider.dto.RiderLocationRequest;
import com.tomato_dev.entities.rider.dto.RiderLocationResponse;
import com.tomato_dev.entities.rider.service.RiderLocationService;

import jakarta.validation.Valid;

@Validated
@RestController
@RequestMapping("/api/riders")
public class RiderLocationController {
    private final RiderLocationService riderLocationService;

    public RiderLocationController(RiderLocationService riderLocationService) {
        this.riderLocationService = riderLocationService;
    }

    @PostMapping("/{id}/location")
    public ResponseEntity<ApiResponse<RiderLocationResponse>> updateLocation(
            @PathVariable UUID id,
            @Valid @RequestBody RiderLocationRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Rider location updated", riderLocationService.updateLocation(id, request)));
    }
}
