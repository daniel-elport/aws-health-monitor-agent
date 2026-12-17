output "repository_url" {
  description = "Push the image here."
  value       = aws_ecr_repository.agent.repository_url
}

output "runtime_arn" {
  description = "What scripts/ask.sh calls."
  value       = aws_bedrockagentcore_agent_runtime.agent.agent_runtime_arn
}

output "region" {
  value = var.region
}
