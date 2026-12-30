output "alb_dns_name" {
  description = "Public DNS name of the backend Application Load Balancer."
  value       = aws_lb.backend.dns_name
}

output "ecr_repository_url" {
  description = "ECR repository URL for pushing backend container images."
  value       = aws_ecr_repository.backend.repository_url
}

output "frontend_bucket_name" {
  description = "S3 bucket hosting the static React dashboard."
  value       = aws_s3_bucket.frontend.bucket
}

output "frontend_cloudfront_url" {
  description = "CloudFront HTTPS URL for the Hookline dashboard."
  value       = "https://${aws_cloudfront_distribution.frontend.domain_name}"
}

output "rds_endpoint" {
  description = "Private PostgreSQL RDS endpoint."
  value       = aws_db_instance.postgres.endpoint
}

output "redis_endpoint" {
  description = "Private ElastiCache Valkey/Redis endpoint."
  value       = aws_elasticache_replication_group.redis.primary_endpoint_address
}
