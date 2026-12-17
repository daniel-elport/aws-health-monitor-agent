#!/usr/bin/env bash
# Builds the image, pushes it and points the agent at it. Safe to run again.
set -euo pipefail
cd "$(dirname "$0")/.."

tag=$(git rev-parse --short=12 HEAD)
if [[ -n $(git status --porcelain) ]]; then
  echo "Commit your changes first. The image is tagged with the commit." >&2
  exit 1
fi

terraform -chdir=infra init -input=false
# The repository has to exist before there can be an image, and the agent needs the image.
terraform -chdir=infra apply -input=false -auto-approve -target=aws_ecr_repository.agent -var "image_tag=$tag"

image="$(terraform -chdir=infra output -raw repository_url):$tag"
region=$(terraform -chdir=infra output -raw region)

aws ecr get-login-password --region "$region" | docker login --username AWS --password-stdin "${image%%/*}"
if ! docker manifest inspect "$image" > /dev/null 2>&1; then
  docker buildx build --platform linux/arm64 --provenance=false --tag "$image" --push .
fi

terraform -chdir=infra apply -input=false -var "image_tag=$tag"
