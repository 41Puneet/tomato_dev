package com.tomato_dev.entities.support.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;

public record SupportAskRequest(
        @NotBlank String question,
        UUID orderId
) {}
