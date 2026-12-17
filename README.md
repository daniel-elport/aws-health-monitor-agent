# AWS Health Monitor Agent

[![CI](https://github.com/daniel-elport/aws-health-monitor-agent/actions/workflows/ci.yml/badge.svg)](https://github.com/daniel-elport/aws-health-monitor-agent/actions/workflows/ci.yml)

Ask what is going on in your AWS account and get an answer you can check. The agent reads alarms, metrics, logs and
recent changes. It has to prove every statement with something it really found, and it cannot change anything.

![The agent explains why a service was slow. Every statement links to its evidence on a timeline.](docs/report.png)

**Java 21 · Spring Boot 4 · Spring AI 2 · Amazon Bedrock AgentCore · Terraform**

## Try it, without an AWS account

You only need Java 21.

```bash
./mvnw spring-boot:run
```

Open <http://localhost:8080>. The demo contains one recorded night in which a small configuration change meets a nightly
batch job. A fixed script plays the part of the model. Everything else is real: the tool calls, the evidence and the
check of the report.

To see a real model investigate the same night on your own machine, start [Ollama](https://ollama.com) and run:

```bash
ollama pull qwen3:8b
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo,ollama
```

## No evidence, no claim

Language models sound just as sure when they are wrong. At three in the morning that is dangerous, so the model does not
have the last word here.

```mermaid
flowchart LR
    Q([Question]) --> I[Model investigates<br/>with read-only tools]
    I -->|up to 14 tool calls| T[(CloudWatch<br/>CloudTrail)]
    T --> L[Ledger numbers<br/>each observation]
    L --> I
    I --> W[Model writes<br/>a report]
    L --> V
    W --> V{Code checks<br/>every statement}
    V -->|proven| A([Answer])
    V -->|not proven| X([Left out,<br/>with the reason])
```

- **Every observation gets an id**, handed out by the code. The model has to cite these ids.
- **A statement with a missing or invented id is removed**, and the report says so. If the main answer falls, the status
  becomes `UNCLEAR`.
- **"Everything is fine" has to be earned.** It is refused if an alarm was active, or if a service was never measured.
- **How well the answer is supported is computed**, not asked for. It depends on how many independent kinds of evidence
  the answer rests on.

The rules take fewer than 100 lines in [`ReportVerifier`](src/main/java/com/codesmart/healthagent/report/ReportVerifier.java).

**What this does not prove:** the check makes sure that an observation exists, not that the conclusion is right. A real
example from testing with `qwen3:1.7b`, a very small model: it found the right deployment and cited it correctly, but
wrote that the connection pool was *increased*. The evidence said "from 20 to 2". This is why the report shows the
evidence next to each statement, why the rating is called support and not confidence, and why you should use a capable
model for real incidents.

## What it can reach

| Protection | Where |
| --- | --- |
| The IAM role only reads. A [test](infra/tests/permissions.tftest.hcl) fails the build if somebody adds a writing action. | [`infra/iam.tf`](infra/iam.tf) |
| Logs are limited to the services you name. | [`infra/iam.tf`](infra/iam.tf) |
| E-mail addresses, passwords, tokens, keys and IBANs are removed before the model sees a line. This works with patterns, so it can miss unusual formats. | [`Redactor`](src/main/java/com/codesmart/healthagent/evidence/Redactor.java) |
| Instructions hidden in log messages find no tool that could do harm. | [`InvestigationTools`](src/main/java/com/codesmart/healthagent/agent/InvestigationTools.java) |
| A limit on tool calls and on the time range keeps the cost of a question small. | [`HealthAgent`](src/main/java/com/codesmart/healthagent/agent/HealthAgent.java) |

## Run it on AWS

You need Terraform 1.11 or newer, Docker, `jq`, the AWS CLI, and access to the model in the Bedrock console.

**1. Name the services to watch** in `infra/terraform.tfvars`. Leave out what a service does not have.

```hcl
services = {
  checkout = {
    alarm_prefix  = "checkout-"
    log_group     = "/ecs/checkout"
    load_balancer = "app/checkout/50dc6c495c0c9188"
    ecs_cluster   = "shop"
    ecs_service   = "checkout"
    db_instance   = "checkout"
  }
}
```

If you use [spring-boot-aws-terraform-starter](https://github.com/daniel-elport/spring-boot-aws-terraform-starter), its
output `health_monitor_agent` is this entry, ready to copy.

**2. Deploy.** The script builds the ARM image, pushes it, and shows the plan before it creates the agent.

```bash
scripts/deploy.sh
```

**3. Ask.**

```bash
scripts/ask.sh "Are all services healthy?"
scripts/ask.sh "Why did checkout return errors this morning?" 12
```

AgentCore runs the container only while somebody asks. You pay for that time, for the tokens of the model and a little
for the stored image. Callers need the IAM permission `bedrock-agentcore:InvokeAgentRuntime`, the agent has no public
address.

Remove everything with `terraform -chdir=infra destroy -var image_tag=none`.

## Decisions worth knowing

**Investigating and writing are two calls.** In the first version the model did both at once. A small model then skipped
the tools and answered straight away. The check caught it, but an empty report helps nobody.

**Finding nothing is an observation.** "No alarm between 04:00 and 06:00" gets an id as well. Without that, the agent
could never prove that all is well.

**Repeated log messages are counted.** Two hundred identical timeouts become one line with a number. The model sees more
of the picture and reads less.

**Metrics are a fixed list.** The model picks one of five, it does not write queries. That is less flexible, but the
answers are comparable and no query can become expensive.

## Structure

```
agent/       the investigation: tools, limits, the two model calls
evidence/    the ledger and the removal of sensitive data
report/      what the model hands in, and the check of it
telemetry/   alarms, metrics, logs and changes, with the AWS implementation
demo/        the recorded night and the scripted model
infra/       Terraform for the runtime, the role and the registry
```

## License

[MIT](LICENSE)
