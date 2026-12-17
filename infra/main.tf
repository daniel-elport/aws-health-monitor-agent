data "aws_caller_identity" "current" {}

locals {
  name    = "health-monitor-agent"
  account = data.aws_caller_identity.current.account_id

  # Same shape as MonitoredService in the application.
  services = [
    for name, service in var.services : {
      name          = name
      alarm-prefix  = service.alarm_prefix
      log-group     = service.log_group
      load-balancer = service.load_balancer
      ecs-cluster   = service.ecs_cluster
      ecs-service   = service.ecs_service
      db-instance   = service.db_instance
    }
  ]
}

resource "aws_ecr_repository" "agent" {
  name                 = local.name
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  image_scanning_configuration {
    scan_on_push = true
  }
}

# Runs the container only while somebody asks, and scales to zero in between.
resource "aws_bedrockagentcore_agent_runtime" "agent" {
  agent_runtime_name = replace(local.name, "-", "_")
  description        = "Explains the state of ${join(", ", keys(var.services))}"
  role_arn           = aws_iam_role.agent.arn

  agent_runtime_artifact {
    container_configuration {
      container_uri = "${aws_ecr_repository.agent.repository_url}:${var.image_tag}"
    }
  }

  # No inbound authorizer is configured, so callers need IAM permission to invoke the runtime.
  network_configuration {
    network_mode = "PUBLIC"
  }

  environment_variables = {
    SPRING_PROFILES_ACTIVE  = "aws"
    AWS_REGION              = var.region
    MODEL_ID                = var.model_id
    SPRING_APPLICATION_JSON = jsonencode({ health-agent = { services = local.services } })
  }

  depends_on = [aws_iam_role_policy.agent]
}
