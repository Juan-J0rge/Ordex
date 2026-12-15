# ORDEX

Plataforma backend de gerenciamento e processamento distribuído de pedidos (simulação de e-commerce),
construída com **Java 21 + Quarkus** (sem Spring), PostgreSQL, RabbitMQ e Redis.

> **Status honesto:** todo o código foi escrito sem acesso ao Maven Central, então **ainda não foi compilado
> nem testado**. O primeiro passo é rodar `mvn verify` (veja abaixo) e corrigir o que aparecer.
> Terraform e Jenkinsfile também não foram validados/executados.

## Stack

Java 21 · Quarkus 3.15 · Hibernate ORM Panache · PostgreSQL 16 · Flyway · RabbitMQ (SmallRye Reactive Messaging)
· Redis · SmallRye Fault Tolerance · OpenAPI/Swagger · JUnit 5 · Mockito · REST Assured · Docker · Jenkins · Terraform (Azure)

## Executando localmente

Pré-requisitos: JDK 21, Maven 3.9+, Docker.

```bash
# 1) Testes (Quarkus Dev Services sobe PostgreSQL, RabbitMQ e Redis em containers automaticamente)
mvn verify

# 2) Modo desenvolvimento com live reload (Dev Services também ativo)
mvn quarkus:dev

# 3) Stack completa (ORDEX + PostgreSQL + RabbitMQ + Redis) — o jeito mais simples de usar
docker compose up --build   # com Podman: podman compose up --build
```

Endereços com `docker compose` (portas escolhidas para não colidir com o PayFlow):
API `http://localhost:8090/api/v1/orders` · Swagger UI `http://localhost:8090/q/swagger-ui`
· Health `http://localhost:8090/q/health` · RabbitMQ UI `http://localhost:15673` (usuário/senha `ordex`/`ordex`).
Com `mvn quarkus:dev` a API fica em `http://localhost:8080`. Senhas e portas: copie `.env.example` para `.env`.

## API

| Método | Rota | Descrição |
|---|---|---|
| POST | `/api/v1/orders` | Cria pedido. Header opcional `Idempotency-Key` (replay → 200) |
| GET | `/api/v1/orders/{id}` | Consulta (cache Redis) |
| GET | `/api/v1/orders?status=&page=&size=` | Lista paginada e filtrável |
| PATCH | `/api/v1/orders/{id}/status` | Atualiza status (transição validada, 409 se inválida) |
| POST | `/api/v1/orders/{id}/cancel` | Cancela |

Exemplos prontos em [`http/orders.http`](http/orders.http). Exemplo rápido:

```bash
curl -i -X POST localhost:8090/api/v1/orders -H 'Content-Type: application/json' -H 'Idempotency-Key: k1' \
  -d '{"customerName":"Ana","customerEmail":"ana@example.com","items":[{"sku":"A-1","quantity":2,"unitPrice":10.50}]}'
```

Ciclo de status: `PENDING → PROCESSING → CONFIRMED`; `FAILED` e `CANCELLED` são terminais; `CONFIRMED` ainda pode ser cancelado.

## Como a confiabilidade funciona

- **Outbox:** o pedido e o evento `order.created` são gravados na mesma transação. Um publicador agendado
  (`SELECT … FOR UPDATE SKIP LOCKED`) envia ao RabbitMQ e marca `PUBLISHED`. Garantia *at-least-once*.
- **Idempotência:** na API (`Idempotency-Key` + índice único) e no consumidor (`processed_events`, PK por `eventId`,
  gravada na mesma transação da mudança de status).
- **Retry + DLQ:** `@Retry` (3 tentativas) no processamento; esgotado, o pedido vira `FAILED` e a mensagem é rejeitada
  e vai para `ordex.order.created.dlq` (ver pela UI do RabbitMQ).
- **Concorrência:** `@Version` (lock otimista) no pedido; conflito → 409.
- **Cache:** cache-aside no Redis com TTL (`ordex.cache.order-ttl`), invalidado **após o commit** em qualquer mudança.
  Se o Redis cair, a API continua via banco.
- **Simular falha:** um item com SKU iniciando em `FAIL-` faz o processamento falhar, útil para ver retry e DLQ.

## Testes

`mvn verify` executa: máquina de estados (JUnit), `OrderService` com Mockito, endpoints com REST Assured,
cache com Redis real e o fluxo assíncrono ponta a ponta (outbox → RabbitMQ → consumidor, falha → `FAILED`,
redelivery duplicado processado uma só vez). Relatório de cobertura JaCoCo em `target/jacoco-report`.

## CI/CD e infraestrutura

- `Jenkinsfile`: checkout → build → testes → qualidade (enforcer: Java 21+, Spring proibido) → artefatos/imagem →
  push no ACR e deploy no Azure Container Apps (com aprovação manual).
- `terraform/`: Resource Group, ACR, Log Analytics, PostgreSQL Flexible Server, Azure Cache for Redis,
  Container Apps (ORDEX e RabbitMQ). Senhas geradas pelo Terraform, nunca no código.
  `cd terraform && cp terraform.tfvars.example terraform.tfvars && terraform init && terraform plan`.
  **Não execute `apply` sem revisar os custos.**

Mais detalhes em [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
