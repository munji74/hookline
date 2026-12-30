variable "project_name" {
  description = "Project name prefix for AWS resources."
  type        = string
  default     = "hookline"
}

variable "environment" {
  description = "Deployment environment name (e.g., demo, staging, prod)."
  type        = string
  default     = "demo"
}

variable "aws_region" {
  description = "AWS region for deployment."
  type        = string
  default     = "us-east-1"
}

variable "vpc_cidr" {
  description = "CIDR block for the Hookline VPC."
  type        = string
  default     = "10.20.0.0/16"
}

variable "db_instance_class" {
  description = "RDS PostgreSQL instance class."
  type        = string
  default     = "db.t4g.micro"
}

variable "db_name" {
  description = "PostgreSQL database name."
  type        = string
  default     = "hookline"
}

variable "db_username" {
  description = "PostgreSQL master username."
  type        = string
  default     = "hookline"
}

variable "db_password" {
  description = "PostgreSQL master password (stored in AWS Secrets Manager)."
  type        = string
  sensitive   = true
}

variable "redis_node_type" {
  description = "ElastiCache Valkey/Redis node type."
  type        = string
  default     = "cache.t4g.micro"
}

variable "mq_instance_type" {
  description = "Amazon MQ RabbitMQ broker instance type."
  type        = string
  default     = "mq.t3.micro"
}

variable "mq_username" {
  description = "Amazon MQ RabbitMQ username."
  type        = string
  default     = "hookline"
}

variable "mq_password" {
  description = "Amazon MQ RabbitMQ password (stored in AWS Secrets Manager)."
  type        = string
  sensitive   = true
}

variable "hookline_encryption_key" {
  description = "Master key used by Hookline to encrypt tenant HMAC signing secrets at rest."
  type        = string
  sensitive   = true
}

variable "backend_image_tag" {
  description = "Container image tag deployed to ECS Fargate."
  type        = string
  default     = "latest"
}

variable "ecs_cpu" {
  description = "Fargate task CPU units."
  type        = number
  default     = 512
}

variable "ecs_memory" {
  description = "Fargate task memory (MiB)."
  type        = number
  default     = 1024
}

variable "ecs_desired_count" {
  description = "Desired number of backend ECS tasks."
  type        = number
  default     = 1
}

variable "skip_final_snapshot" {
  description = "Skip RDS final snapshot and allow non-empty S3 bucket destroy (set true for demo teardown)."
  type        = bool
  default     = true
}
