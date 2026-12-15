package com.ordex.service;

import com.ordex.messaging.OrderEvent;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.faulttolerance.Retry;

/**
 * Camada de resiliência: reexecuta o processamento transacional em caso de falha
 * (inclusive conflitos de versão). Esgotadas as tentativas, a exceção sobe e o
 * consumidor rejeita a mensagem, que vai para a DLQ.
 */
@ApplicationScoped
public class OrderProcessingService {

    private final OrderProcessor processor;

    public OrderProcessingService(OrderProcessor processor) {
        this.processor = processor;
    }

    @Retry(maxRetries = 3, delay = 200, jitter = 50, retryOn = Exception.class)
    public void process(OrderEvent event) {
        processor.handle(event);
    }
}
