#!/bin/sh
set -eu

REGION="us-east-1"
BUCKET="fiapx-videos-bucket"

echo "=== Inicializando recursos AWS no LocalStack ==="

awslocal s3 mb "s3://${BUCKET}" --region "${REGION}" || true

# DLQ e Fila principal de processamento
PROC_DLQ_URL=$(awslocal sqs create-queue \
  --queue-name video-processing-dlq \
  --region "${REGION}" \
  --query 'QueueUrl' --output text)

PROC_DLQ_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "${PROC_DLQ_URL}" \
  --attribute-names QueueArn \
  --region "${REGION}" \
  --query 'Attributes.QueueArn' --output text)

awslocal sqs create-queue \
  --queue-name video-processing-queue \
  --region "${REGION}" \
  --attributes "{\"VisibilityTimeout\":\"300\",\"ReceiveMessageWaitTimeSeconds\":\"20\",\"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"${PROC_DLQ_ARN}\\\",\\\"maxReceiveCount\\\":\\\"3\\\"}\"}" >/dev/null

# Topico SNS de eventos de video
TOPIC_ARN=$(awslocal sns create-topic \
  --name video-events-topic \
  --region "${REGION}" \
  --query 'TopicArn' --output text)

# Fila de atualizacao de status (recebe todos os eventos)
STATUS_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name video-status-updates-queue \
  --region "${REGION}" \
  --query 'QueueUrl' --output text)

STATUS_QUEUE_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "${STATUS_QUEUE_URL}" \
  --attribute-names QueueArn \
  --region "${REGION}" \
  --query 'Attributes.QueueArn' --output text)

awslocal sns subscribe \
  --topic-arn "${TOPIC_ARN}" \
  --protocol sqs \
  --notification-endpoint "${STATUS_QUEUE_ARN}" \
  --region "${REGION}" >/dev/null

# DLQ e Fila de notificacoes (FilterPolicy apenas para video.failed)
NOTIF_DLQ_URL=$(awslocal sqs create-queue \
  --queue-name video-notifications-dlq \
  --region "${REGION}" \
  --query 'QueueUrl' --output text)

NOTIF_DLQ_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "${NOTIF_DLQ_URL}" \
  --attribute-names QueueArn \
  --region "${REGION}" \
  --query 'Attributes.QueueArn' --output text)

NOTIF_QUEUE_URL=$(awslocal sqs create-queue \
  --queue-name video-notifications-queue \
  --region "${REGION}" \
  --attributes "{\"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"${NOTIF_DLQ_ARN}\\\",\\\"maxReceiveCount\\\":\\\"3\\\"}\"}" \
  --query 'QueueUrl' --output text)

NOTIF_QUEUE_ARN=$(awslocal sqs get-queue-attributes \
  --queue-url "${NOTIF_QUEUE_URL}" \
  --attribute-names QueueArn \
  --region "${REGION}" \
  --query 'Attributes.QueueArn' --output text)

awslocal sns subscribe \
  --topic-arn "${TOPIC_ARN}" \
  --protocol sqs \
  --notification-endpoint "${NOTIF_QUEUE_ARN}" \
  --attributes '{"FilterPolicy":"{\"eventType\":[\"video.failed\"]}"}' \
  --region "${REGION}" >/dev/null

echo "=== Recursos LocalStack prontos ==="
echo "Bucket S3: ${BUCKET}"
echo "Topic SNS: ${TOPIC_ARN}"
echo "Filas SQS: video-processing-queue (+DLQ), video-status-updates-queue, video-notifications-queue (+DLQ)"
