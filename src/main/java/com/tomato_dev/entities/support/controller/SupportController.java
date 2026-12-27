package com.tomato_dev.entities.support.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tomato_dev.entities.support.dto.SupportAskRequest;
import com.tomato_dev.entities.support.dto.SupportAskResponse;
import com.tomato_dev.entities.support.service.GroundedSupportService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/support")
public class SupportController {
    private final GroundedSupportService supportService;

    public SupportController(GroundedSupportService supportService) {
        this.supportService = supportService;
    }

    @PostMapping("/ask")
    public ResponseEntity<SupportAskResponse> ask(@Valid @RequestBody SupportAskRequest request) {
        return ResponseEntity.ok(supportService.ask(request));
    }
}
