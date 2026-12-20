# Script de teste ponta a ponta local (Windows PowerShell)
# Requer o docker-compose.yml em execucao: docker compose up -d --build

$ErrorActionPreference = "Stop"

$bucket = "fiapx-videos-bucket"
$userId = "11111111-1111-1111-1111-111111111111"
$videoOkId = [guid]::NewGuid().ToString()
$videoBadId = [guid]::NewGuid().ToString()
$queueUrl = "http://localhost:4566/000000000000/video-processing-queue"
$statusQueueUrl = "http://localhost:4566/000000000000/video-status-updates-queue"
$notifQueueUrl = "http://localhost:4566/000000000000/video-notifications-queue"

Write-Host "1. Verificando saude do worker..." -ForegroundColor Cyan
$health = Invoke-RestMethod -Uri "http://localhost:8082/actuator/health"
Write-Host "   Status: $($health.status)" -ForegroundColor Green

Write-Host "2. Gerando video MP4 de teste (3s) usando ffmpeg do container worker..." -ForegroundColor Cyan
$workerContainer = (docker compose ps -q fiapx-video-worker | Select-Object -First 1).Trim()
if (-not $workerContainer) {
    throw "Container fiapx-video-worker nao encontrado. Execute 'docker compose up -d --build' antes."
}

$tmpDir = Join-Path $env:TEMP "fiapx-local-test"
New-Item -ItemType Directory -Force -Path $tmpDir | Out-Null
$validVideoHost = Join-Path $tmpDir "sample.mp4"
$corruptVideoHost = Join-Path $tmpDir "corrupt.mp4"

docker exec $workerContainer ffmpeg -y -f lavfi -i testsrc=duration=3:size=320x240:rate=10 -pix_fmt yuv420p /tmp/sample.mp4 2>$null
docker cp "${workerContainer}:/tmp/sample.mp4" $validVideoHost
docker exec $workerContainer rm -f /tmp/sample.mp4
Set-Content -Path $corruptVideoHost -Value "conteudo-invalido-nao-e-video" -NoNewline

Write-Host "3. Fazendo upload dos videos (valido e corrompido) no LocalStack S3..." -ForegroundColor Cyan
docker cp $validVideoHost fiapx-localstack:/tmp/sample.mp4
docker cp $corruptVideoHost fiapx-localstack:/tmp/corrupt.mp4

$okKey = "raw/$userId/$videoOkId/sample.mp4"
$badKey = "raw/$userId/$videoBadId/corrupt.mp4"

docker exec fiapx-localstack awslocal s3 cp /tmp/sample.mp4 "s3://$bucket/$okKey"
docker exec fiapx-localstack awslocal s3 cp /tmp/corrupt.mp4 "s3://$bucket/$badKey"

Write-Host "4. Publicando mensagens video.uploaded na fila SQS..." -ForegroundColor Cyan
$msgOk = @{
    eventId       = [guid]::NewGuid().ToString()
    eventType     = "video.uploaded"
    version       = "1.0"
    correlationId = "corr-ok-$videoOkId"
    timestamp     = (Get-Date).ToUniversalTime().ToString("o")
    payload       = @{
        videoId          = $videoOkId
        userId           = $userId
        userEmail        = "aluno@fiap.com.br"
        originalFilename = "sample.mp4"
        rawS3Bucket      = $bucket
        rawS3Key         = $okKey
        fps              = 1
    }
} | ConvertTo-Json -Depth 5 -Compress

$msgBad = @{
    eventId       = [guid]::NewGuid().ToString()
    eventType     = "video.uploaded"
    version       = "1.0"
    correlationId = "corr-bad-$videoBadId"
    timestamp     = (Get-Date).ToUniversalTime().ToString("o")
    payload       = @{
        videoId          = $videoBadId
        userId           = $userId
        userEmail        = "aluno@fiap.com.br"
        originalFilename = "corrupt.mp4"
        rawS3Bucket      = $bucket
        rawS3Key         = $badKey
        fps              = 1
    }
} | ConvertTo-Json -Depth 5 -Compress

$msgOkFile = Join-Path $tmpDir "msg-ok.json"
$msgBadFile = Join-Path $tmpDir "msg-bad.json"
[System.IO.File]::WriteAllText($msgOkFile, $msgOk, [System.Text.UTF8Encoding]::new($false))
[System.IO.File]::WriteAllText($msgBadFile, $msgBad, [System.Text.UTF8Encoding]::new($false))

docker cp $msgOkFile fiapx-localstack:/tmp/msg-ok.json
docker cp $msgBadFile fiapx-localstack:/tmp/msg-bad.json

docker exec fiapx-localstack awslocal sqs send-message --queue-url $queueUrl --message-body file:///tmp/msg-ok.json | Out-Null
docker exec fiapx-localstack awslocal sqs send-message --queue-url $queueUrl --message-body file:///tmp/msg-bad.json | Out-Null

Write-Host "5. Aguardando processamento (6s)..." -ForegroundColor Cyan
Start-Sleep -Seconds 6

Write-Host "6. Verificando ZIP gerado no S3..." -ForegroundColor Cyan
docker exec fiapx-localstack awslocal s3 ls "s3://$bucket/processed/$userId/$videoOkId/"

Write-Host "7. Eventos publicados em video-status-updates-queue:" -ForegroundColor Cyan
docker exec fiapx-localstack awslocal sqs receive-message --queue-url $statusQueueUrl --max-number-of-messages 10 --wait-time-seconds 2

Write-Host "8. Eventos filtrados (FAILED) em video-notifications-queue:" -ForegroundColor Cyan
docker exec fiapx-localstack awslocal sqs receive-message --queue-url $notifQueueUrl --max-number-of-messages 10 --wait-time-seconds 2

Write-Host "9. Metricas Prometheus (fiapx_*):" -ForegroundColor Cyan
(Invoke-RestMethod -Uri "http://localhost:8082/actuator/prometheus") -split "`n" | Where-Object { $_ -match "^fiapx_" }
