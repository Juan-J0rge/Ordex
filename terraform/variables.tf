variable "subscription_id" {
  description = "ID da assinatura Azure."
  type        = string
}

variable "environment" {
  description = "Nome do ambiente (dev, staging, prod)."
  type        = string
  default     = "dev"
}

variable "location" {
  description = "Região Azure."
  type        = string
  default     = "brazilsouth"
}

variable "app_image" {
  description = "Imagem do ORDEX (ex.: <acr>.azurecr.io/ordex:1). Publique no ACR antes do segundo apply."
  type        = string
}

variable "db_sku" {
  description = "SKU do PostgreSQL Flexible Server."
  type        = string
  default     = "B_Standard_B1ms"
}

variable "redis_sku" {
  description = "SKU do Azure Cache for Redis (Basic/Standard)."
  type        = string
  default     = "Basic"
}

variable "tags" {
  type    = map(string)
  default = { project = "ordex" }
}
