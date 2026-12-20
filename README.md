# fiapx-video-worker

Microsserviço **Worker** da plataforma **FIAP X — Sistema de Processamento de Vídeos** (Pós-Tech FIAP — Software Architecture / SOAT Fase 5).

Responsável por consumir jobs de vídeos da fila **AWS SQS**, baixar o vídeo bruto do **AWS S3**, extrair os frames com **FFmpeg**, compactá-los em `.zip`, enviá-lo de volta ao **S3** e publicar os eventos de ciclo de vida no **AWS SNS** (`video.processing.started`, `video.processed` e `video.failed`).

---

## Arquitetura (Clean Architecture)

```text
src/main/java/com/fiapx/videoworker/
├── domain/              # Java puro: modelos, exceções permanentes/transientes e gateways (portas)
├── application/         # Java puro: ProcessVideoUseCaseImpl, ProcessOutcome e portas de relógio/ID
├── interfaces/          # Adapters de entrada: SqsVideoQueuePoller e SqsVideoMessageProcessor
└── infrastructure/      # Adapters de saída: AWS S3/SQS/SNS, FFmpeg, ZIP, Workspace, Micrometer
```

As regras de dependência entre camadas são validadas automaticamente em todo build via **ArchUnit** (`CleanArchitectureTest`).

### Principais Características
- **Java 21** + **Spring Boot 3.3** com *Virtual Threads* habilitadas.
- **Processamento paralelo e escalável:** múltiplos threads concorrentes por instância (`WORKER_CONCURRENCY`) e pronto para auto-scaling orientado a fila (**KEDA** no EKS).
- **Idempotência:** chave determinística `processed/{userId}/{videoId}/frames.zip` verificada antes do processamento.
- **Resiliência e Manual ACK:**
  - Erros permanentes (formato inválido, vídeo corrompido, zero frames, arquivo inexistente no S3) publicam `video.failed` imediatamente e removem a mensagem da fila.
  - Erros transientes (timeout S3/FFmpeg, indisponibilidade temporária) mantêm a mensagem na fila para retry automático da SQS; na última tentativa (`receiveCount >= maxReceiveCount`), publica `video.failed` antes de seguir para a DLQ.
- **Observabilidade:** logs estruturados JSON (MDC com `correlationId`, `videoId`, `userId`), healthchecks Kubernetes (`/actuator/health/liveness` e `/readiness`) e métricas **Prometheus** (`/actuator/prometheus`).

---

## Execução Local com Docker Compose (Recomendado)

Pré-requisitos: **Docker** com Docker Compose.

### 1. Subir o ambiente local (LocalStack + Worker + Prometheus)

```bash
docker compose up -d --build
```

Para demonstrar **processamento paralelo com múltiplas réplicas**:
```bash
docker compose up -d --build --scale fiapx-video-worker=2
```
*(Ao escalar réplicas, remova o mapeamento fixo de porta `8082:8082` ou use range `8082-8085:8082`.)*

O script `docker/localstack/init-aws.sh` cria automaticamente no LocalStack:
- Bucket S3: `fiapx-videos-bucket`
- Filas SQS: `video-processing-queue`, `video-processing-dlq`, `video-status-updates-queue`, `video-notifications-queue`, `video-notifications-dlq`
- Tópico SNS: `video-events-topic` com fan-out para status e *FilterPolicy* (`eventType = video.failed`) para notificações

### 2. Executar o teste ponta a ponta local (Windows PowerShell)

```powershell
.\scripts\test-local.ps1
```

O script gera um vídeo MP4 válido (via `ffmpeg` do container) e um vídeo corrompido, envia ambos ao S3, publica mensagens na fila `video-processing-queue` e exibe:
- O arquivo `frames.zip` gerado no S3
- Os eventos recebidos na fila `video-status-updates-queue`
- O evento filtrado `video.failed` na fila `video-notifications-queue`
- As métricas `fiapx_*` expostas em `http://localhost:8082/actuator/prometheus`

### 3. Endpoints Locais
- **Health:** `http://localhost:8082/actuator/health`
- **Métricas Prometheus:** `http://localhost:8082/actuator/prometheus`
- **Prometheus UI:** `http://localhost:9090`
- **LocalStack:** `http://localhost:4566`

---

## Execução de Testes (Maven)

Pré-requisitos: **JDK 21+** e **Maven 3.9+**.

```bash
# Testes unitários + ArchUnit + relatório JaCoCo
mvn test

# Testes unitários + integração (Testcontainers + LocalStack) + verificação de cobertura
mvn verify
```

---

## Principais Variáveis de Ambiente

| Variável | Padrão | Descrição |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | *(vazio)* | Use `local` para LocalStack e logs legíveis; omita/use `aws` em produção (JSON + IRSA). |
| `AWS_REGION` | `us-east-1` | Região AWS. |
| `AWS_ENDPOINT_URL` | *(vazio)* | Endpoint do LocalStack (ex.: `http://localstack:4566`). Vazio na AWS real. |
| `AWS_S3_PATH_STYLE_ACCESS` | `false` | `true` para LocalStack, `false` na AWS. |
| `SQS_VIDEO_PROCESSING_QUEUE_URL` | `http://localhost:4566/...` | URL da fila de entrada `video-processing-queue`. |
| `SNS_VIDEO_EVENTS_TOPIC_ARN` | `arn:aws:sns:...` | ARN do tópico `video-events-topic`. |
| `S3_OUTPUT_BUCKET` | `fiapx-videos-bucket` | Bucket S3 de destino dos ZIPs. |
| `WORKER_CONCURRENCY` | `2` | Quantidade de threads consumidoras por instância. |
| `WORKER_DEFAULT_FPS` | `1` | Frames extraídos por segundo caso o evento não informe `fps`. |
| `FFMPEG_TIMEOUT_SECONDS` | `240` | Tempo máximo de execução do `ffmpeg` por vídeo. |
| `SQS_MAX_RECEIVE_COUNT` | `3` | Deve coincidir com o `maxReceiveCount` da RedrivePolicy da fila SQS. |
