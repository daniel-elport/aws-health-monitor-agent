# Whatever the model asks for, this role decides what is possible. Apart from the agent's own log, it only reads.

data "aws_iam_policy_document" "trust" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["bedrock-agentcore.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [local.account]
    }

    condition {
      test     = "ArnLike"
      variable = "aws:SourceArn"
      values   = ["arn:aws:bedrock-agentcore:${var.region}:${local.account}:*"]
    }
  }
}

resource "aws_iam_role" "agent" {
  name               = local.name
  assume_role_policy = data.aws_iam_policy_document.trust.json
}

data "aws_iam_policy_document" "agent" {
  # CloudWatch metrics, alarm history and CloudTrail lookups cannot be limited to single resources.
  statement {
    sid = "ReadSignals"
    actions = [
      "cloudwatch:DescribeAlarms",
      "cloudwatch:DescribeAlarmHistory",
      "cloudwatch:GetMetricData",
      "cloudtrail:LookupEvents",
    ]
    resources = ["*"]
  }

  # Logs can contain anything, so the agent only gets the groups of the services it watches.
  dynamic "statement" {
    for_each = length(local.log_groups) > 0 ? [1] : []

    content {
      sid     = "ReadServiceLogs"
      actions = ["logs:FilterLogEvents"]
      resources = [
        for group in local.log_groups : "arn:aws:logs:${var.region}:${local.account}:log-group:${group}:*"
      ]
    }
  }

  statement {
    sid     = "AskTheModel"
    actions = ["bedrock:InvokeModel"]
    resources = [
      "arn:aws:bedrock:${var.region}:${local.account}:inference-profile/${var.model_id}",
      # The profile forwards to this model in other regions.
      "arn:aws:bedrock:*::foundation-model/${replace(var.model_id, "/^[a-z]+\\./", "")}",
    ]
  }

  statement {
    sid       = "PullImage"
    actions   = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer"]
    resources = [aws_ecr_repository.agent.arn]
  }

  statement {
    sid       = "SignInToRegistry"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid       = "WriteOwnLog"
    actions   = ["logs:CreateLogGroup", "logs:CreateLogStream", "logs:PutLogEvents", "logs:DescribeLogStreams"]
    resources = ["arn:aws:logs:${var.region}:${local.account}:log-group:/aws/bedrock-agentcore/runtimes/*"]
  }

  statement {
    sid       = "FindOwnLog"
    actions   = ["logs:DescribeLogGroups"]
    resources = ["arn:aws:logs:${var.region}:${local.account}:log-group:*"]
  }
}

locals {
  log_groups = [for service in var.services : service.log_group if service.log_group != null]
}

resource "aws_iam_role_policy" "agent" {
  name   = "read-only"
  role   = aws_iam_role.agent.id
  policy = data.aws_iam_policy_document.agent.json
}
