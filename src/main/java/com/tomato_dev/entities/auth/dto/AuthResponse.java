package com.tomato_dev.entities.auth.dto;

import java.util.UUID;

public record AuthResponse(
    UUID userId,
    String fullName,
    String email,
    String role,
    String tokenType,
    String accessToken,
    long expiresIn
){}
