package com.ordex.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateOrderRequest(
        @NotBlank @Size(max = 120) String customerName,
        @NotBlank @Email @Size(max = 255) String customerEmail,
        @NotEmpty @Size(max = 100) List<@Valid OrderItemRequest> items) {
}
