package com.ordex.cache;

import java.util.UUID;

/** Evento CDI disparado quando um pedido muda. Observado somente após o commit. */
public record OrderChanged(UUID orderId) {
}
