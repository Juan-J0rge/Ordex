# Arquitetura do ORDEX

Monólito modular (um único deploy) com fronteiras claras entre camadas. Não há microsserviços porque o
domínio não justifica; o consumidor RabbitMQ roda no mesmo processo, mas pode ser extraído depois sem mudar o contrato dos eventos.

```mermaid
flowchart LR
  C[Cliente] -->|REST| R[OrderResource]
  R --> S[OrderService]
  S -->|mesma transação| DB[(PostgreSQL<br/>orders + outbox_events)]
  S <-->|cache-aside| RD[(Redis)]
  OP[OutboxPublisher<br/>scheduler + SKIP LOCKED] --> DB
  OP -->|order.created| MQ{{RabbitMQ<br/>exchange ordex.orders}}
  MQ --> Q[ordex.order.created]
  Q --> CO[OrderEventConsumer]
  CO --> PS[OrderProcessingService<br/>@Retry x3]
  PS --> P[OrderProcessor<br/>tx: processed_events + status]
  P --> DB
  Q -. nack sem requeue .-> DLQ[ordex.order.created.dlq]
```

## Camadas (`com.ordex`)

| Pacote | Responsabilidade |
|---|---|
| `resource` | Endpoints REST, validação de entrada, códigos HTTP |
| `service` | Regras de negócio e transações |
| `repository` | Acesso a dados (Panache repositories) |
| `entity` / `domain` | Modelo persistente e máquina de estados |
| `dto` / `mapper` | Contratos da API e conversão |
| `messaging` | Outbox publisher, consumidor, eventos |
| `cache` | Redis e invalidação pós-commit |
| `exception` | Exceções de negócio e mapeamento para HTTP |

## Decisões

1. **Outbox em vez de publicar direto:** evita o problema do dual-write (pedido salvo sem evento, ou evento sem pedido).
2. **At-least-once + consumidor idempotente:** exactly-once não existe de fato entre banco e broker; duplicatas são absorvidas por `processed_events`.
3. **Marca de processamento e mudança de status na mesma transação:** uma falha desfaz ambas, e o retry recomeça limpo.
4. **Lock otimista (`@Version`)** em vez de lock pessimista nas entidades: baixa contenção esperada e sem bloqueios.
5. **Invalidação de cache pós-commit** (`TransactionPhase.AFTER_SUCCESS`): nunca reabastece o cache com estado não confirmado.
6. **RabbitMQ no Azure:** não existe serviço gerenciado; roda como Container App. Alternativa de produção: Azure Service Bus.

## Limitações conhecidas

- Apenas `order.created` tem consumidor; `order.cancelled` é publicado (ponto de extensão), sem fila ligada.
- Cache cobre consulta por ID; listagens não são cacheadas.
- Terraform usa acesso público ao PostgreSQL com regra "serviços Azure"; produção deve usar VNet/private endpoint.
