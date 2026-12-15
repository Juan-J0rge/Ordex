package com.ordex.dto;

/** Resultado da criação: created=false indica replay de uma Idempotency-Key já usada. */
public record CreateResult(OrderResponse order, boolean created) {
}
