# The agent must not be able to change anything. This is checked on the policy itself, without an AWS account.

provider "aws" {
  region                      = "eu-central-1"
  access_key                  = "test"
  secret_key                  = "test"
  skip_credentials_validation = true
  skip_requesting_account_id  = true
  skip_metadata_api_check     = true
}

override_data {
  target = data.aws_caller_identity.current
  values = { account_id = "123456789012" }
}

variables {
  image_tag = "test"
  services = {
    shop   = { log_group = "/ecs/shop", alarm_prefix = "shop-" }
    worker = {}
  }
}

run "the_agent_can_only_read" {
  command = plan

  assert {
    condition = alltrue([
      for action in flatten([for s in data.aws_iam_policy_document.agent.statement : tolist(s.actions) if s.sid != "WriteOwnLog"]) :
      can(regex(":(Get|Describe|Lookup|Filter|BatchGet|InvokeModel$)", action))
    ])
    error_message = "Only reading actions are allowed outside of the agent's own log."
  }

  assert {
    condition = flatten([
      for s in data.aws_iam_policy_document.agent.statement : tolist(s.resources) if s.sid == "ReadServiceLogs"
    ]) == ["arn:aws:logs:eu-central-1:123456789012:log-group:/ecs/shop:*"]
    error_message = "The agent may only read the logs of the services it watches."
  }

  assert {
    condition = contains(flatten([
      for s in data.aws_iam_policy_document.agent.statement : tolist(s.resources) if s.sid == "AskTheModel"
    ]), "arn:aws:bedrock:*::foundation-model/anthropic.claude-haiku-5-5")
    error_message = "The model behind the inference profile must be allowed."
  }
}

run "a_plain_model_id_is_rejected_early" {
  command = plan

  variables {
    model_id = "anthropic.claude-haiku-5-5"
  }

  expect_failures = [var.model_id]
}
