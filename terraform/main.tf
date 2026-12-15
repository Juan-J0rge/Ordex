locals {
  suffix = "${var.environment}-${random_string.suffix.result}"
}

resource "random_string" "suffix" {
  length  = 5
  upper   = false
  special = false
}

# Segredos gerados pelo Terraform: ficam no state (proteja o backend remoto) e nunca no Git.
resource "random_password" "db" {
  length  = 24
  special = false
}

resource "random_password" "rabbitmq" {
  length  = 24
  special = false
}

resource "azurerm_resource_group" "main" {
  name     = "rg-ordex-${var.environment}"
  location = var.location
  tags     = var.tags
}

# ---------- Registro de imagens ----------
resource "azurerm_container_registry" "acr" {
  name                = "ordexacr${random_string.suffix.result}"
  resource_group_name = azurerm_resource_group.main.name
  location            = azurerm_resource_group.main.location
  sku                 = "Basic"
  admin_enabled       = true
  tags                = var.tags
}

# ---------- Observabilidade ----------
resource "azurerm_log_analytics_workspace" "main" {
  name                = "log-ordex-${local.suffix}"
  resource_group_name = azurerm_resource_group.main.name
  location            = azurerm_resource_group.main.location
  sku                 = "PerGB2018"
  retention_in_days   = 30
  tags                = var.tags
}

# ---------- PostgreSQL ----------
resource "azurerm_postgresql_flexible_server" "db" {
  name                          = "psql-ordex-${local.suffix}"
  resource_group_name           = azurerm_resource_group.main.name
  location                      = azurerm_resource_group.main.location
  version                       = "16"
  sku_name                      = var.db_sku
  storage_mb                    = 32768
  administrator_login           = "ordex"
  administrator_password        = random_password.db.result
  public_network_access_enabled = true
  tags                          = var.tags

  lifecycle {
    ignore_changes = [zone]
  }
}

resource "azurerm_postgresql_flexible_server_database" "ordex" {
  name      = "ordex"
  server_id = azurerm_postgresql_flexible_server.db.id
  charset   = "UTF8"
  collation = "en_US.utf8"
}

# Libera apenas serviços Azure (0.0.0.0). Em produção, prefira VNet + private endpoint.
resource "azurerm_postgresql_flexible_server_firewall_rule" "azure_services" {
  name             = "allow-azure-services"
  server_id        = azurerm_postgresql_flexible_server.db.id
  start_ip_address = "0.0.0.0"
  end_ip_address   = "0.0.0.0"
}

# ---------- Redis ----------
resource "azurerm_redis_cache" "redis" {
  name                 = "redis-ordex-${local.suffix}"
  resource_group_name  = azurerm_resource_group.main.name
  location             = azurerm_resource_group.main.location
  capacity             = 0
  family               = "C"
  sku_name             = var.redis_sku
  minimum_tls_version  = "1.2"
  non_ssl_port_enabled = false
  tags                 = var.tags
}

# ---------- Container Apps ----------
resource "azurerm_container_app_environment" "main" {
  name                       = "cae-ordex-${local.suffix}"
  resource_group_name        = azurerm_resource_group.main.name
  location                   = azurerm_resource_group.main.location
  log_analytics_workspace_id = azurerm_log_analytics_workspace.main.id
  tags                       = var.tags
}

# A Azure não tem RabbitMQ gerenciado: roda como Container App interno (TCP 5672).
# Para produção real, avalie Azure Service Bus ou um volume persistente para o broker.
resource "azurerm_container_app" "rabbitmq" {
  name                         = "ca-rabbitmq-${var.environment}"
  container_app_environment_id = azurerm_container_app_environment.main.id
  resource_group_name          = azurerm_resource_group.main.name
  revision_mode                = "Single"
  tags                         = var.tags

  secret {
    name  = "rabbitmq-password"
    value = random_password.rabbitmq.result
  }

  template {
    min_replicas = 1
    max_replicas = 1

    container {
      name   = "rabbitmq"
      image  = "rabbitmq:3.13-alpine"
      cpu    = 0.5
      memory = "1Gi"

      env {
        name  = "RABBITMQ_DEFAULT_USER"
        value = "ordex"
      }
      env {
        name        = "RABBITMQ_DEFAULT_PASS"
        secret_name = "rabbitmq-password"
      }
    }
  }

  ingress {
    external_enabled = false
    target_port      = 5672
    exposed_port     = 5672
    transport        = "tcp"

    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }
}

resource "azurerm_container_app" "ordex" {
  name                         = "ca-ordex-${var.environment}"
  container_app_environment_id = azurerm_container_app_environment.main.id
  resource_group_name          = azurerm_resource_group.main.name
  revision_mode                = "Single"
  tags                         = var.tags

  registry {
    server               = azurerm_container_registry.acr.login_server
    username             = azurerm_container_registry.acr.admin_username
    password_secret_name = "acr-password"
  }

  secret {
    name  = "acr-password"
    value = azurerm_container_registry.acr.admin_password
  }
  secret {
    name  = "db-password"
    value = random_password.db.result
  }
  secret {
    name  = "rabbitmq-password"
    value = random_password.rabbitmq.result
  }
  secret {
    name  = "redis-url"
    value = "rediss://:${azurerm_redis_cache.redis.primary_access_key}@${azurerm_redis_cache.redis.hostname}:${azurerm_redis_cache.redis.ssl_port}"
  }

  template {
    min_replicas = 1
    max_replicas = 3

    container {
      name   = "ordex"
      image  = var.app_image
      cpu    = 0.5
      memory = "1Gi"

      env {
        name  = "ORDEX_DB_URL"
        value = "jdbc:postgresql://${azurerm_postgresql_flexible_server.db.fqdn}:5432/${azurerm_postgresql_flexible_server_database.ordex.name}?sslmode=require"
      }
      env {
        name  = "ORDEX_DB_USER"
        value = azurerm_postgresql_flexible_server.db.administrator_login
      }
      env {
        name        = "ORDEX_DB_PASSWORD"
        secret_name = "db-password"
      }
      env {
        name  = "ORDEX_RABBITMQ_HOST"
        value = azurerm_container_app.rabbitmq.name
      }
      env {
        name  = "ORDEX_RABBITMQ_USER"
        value = "ordex"
      }
      env {
        name        = "ORDEX_RABBITMQ_PASSWORD"
        secret_name = "rabbitmq-password"
      }
      env {
        name        = "ORDEX_REDIS_URL"
        secret_name = "redis-url"
      }

      liveness_probe {
        transport = "HTTP"
        path      = "/q/health/live"
        port      = 8080
      }
      readiness_probe {
        transport = "HTTP"
        path      = "/q/health/ready"
        port      = 8080
      }
    }
  }

  ingress {
    external_enabled = true
    target_port      = 8080
    transport        = "http"

    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }
}
