variable "region" {
  description = "Region of the agent. It watches services in the same region."
  type        = string
  default     = "eu-central-1"
}

variable "image_tag" {
  description = "Tag of the container image in the repository this configuration creates."
  type        = string
}

variable "model_id" {
  description = "Bedrock inference profile. The eu prefix keeps requests inside the EU."
  type        = string
  default     = "eu.anthropic.claude-haiku-5-5"

  validation {
    condition     = can(regex("^(eu|us|apac|au|jp|global)\\.", var.model_id))
    error_message = "Use the id of an inference profile, for example eu.anthropic.claude-haiku-5-5."
  }
}

variable "services" {
  description = "What the agent watches. The key is the name people use. Leave out what a service does not have."
  type = map(object({
    alarm_prefix  = optional(string)
    log_group     = optional(string)
    load_balancer = optional(string) # ARN suffix: app/<name>/<id>
    ecs_cluster   = optional(string)
    ecs_service   = optional(string)
    db_instance   = optional(string)
  }))

  validation {
    condition     = length(var.services) > 0
    error_message = "Name at least one service."
  }
}
