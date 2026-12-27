package com.tomato_dev.entities.eval.dto;

import java.math.BigDecimal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record EvalActorsRequest(
        @NotNull @Min(0) Integer riders,
        @NotNull @Min(0) Integer restaurants,
        @NotNull @Min(0) Integer customers,
        @NotNull @Valid Near near,
        @NotNull @Min(1) @Max(1000) Integer rider_capacity
) {
    public record Near(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal lat,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal lng
    ) {}
}
