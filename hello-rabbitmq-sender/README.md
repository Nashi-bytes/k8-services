# Hello RabbitMQ Sender

A Spring Boot application that sends "Hello World" messages to RabbitMQ every 30 seconds.

## Features

- Sends "Hello World" messages to RabbitMQ every 30 seconds
- Configurable RabbitMQ connection via environment variables
- Health check endpoints via Spring Boot Actuator
- Dockerized for easy deployment
- Kubernetes-ready with deployment manifests
- Message counter with timestamp in each message

## Requirements

- Java 17 or higher
- Maven 3.6+
- Docker (for containerization)
- Kubernetes cluster (for K8s deployment)
- RabbitMQ instance running at http://10.194.80.166:15672/

## Configuration

### Environment Variables

| Variable | Default | Description |
|----------|---------|-------------|
| `RABBITMQ_HOST` | 10.194.80.166 | RabbitMQ server host |
| `RABBITMQ_PORT` | 5672 | RabbitMQ server port (AMQP) |
| `RABBITMQ_USERNAME` | guest | RabbitMQ username |
| `RABBITMQ_PASSWORD` | guest | RabbitMQ password |

## Building the Application

### Build with Maven

```bash
mvn clean package
```

### Build Docker Image

```bash
docker build -t hello-rabbitmq-sender:1.0.0 .
```

### Or use the build script

```bash
build.bat
```

## Running the Application

### Run Locally

```bash
mvn spring-boot:run
```

### Run with Docker

```bash
docker run -d \
  -p 8080:8080 \
  -e RABBITMQ_HOST=10.194.80.166 \
  -e RABBITMQ_USERNAME=guest \
  -e RABBITMQ_PASSWORD=guest \
  hello-rabbitmq-sender:1.0.0
```

### Run with Docker Compose

```bash
docker-compose up -d
```

## Deploying to Kubernetes

### Deploy to Kubernetes

```bash
kubectl apply -f k8s-deployment.yaml
```

### Or use the deploy script

```bash
deploy.bat
```

### Check Deployment Status

```bash
kubectl get pods -l app=hello-rabbitmq-sender
kubectl get svc hello-rabbitmq-sender
```

### View Logs

```bash
kubectl logs -f -l app=hello-rabbitmq-sender
```

### Delete Deployment

```bash
kubectl delete -f k8s-deployment.yaml
```

## API Endpoints

- `GET /` - Application info and status
- `GET /actuator/health` - Health check endpoint
- `GET /actuator/info` - Application information

## Accessing the Application

Once running, access the application at:

- Local: http://localhost:8080
- Kubernetes: Use the service endpoint or port-forward:
  ```bash
  kubectl port-forward svc/hello-rabbitmq-sender 8080:8080
  ```

## Message Format

The application sends messages in the following format:

```
Hello World - Message #1 at 2026-02-05T10:30:00
Hello World - Message #2 at 2026-02-05T10:30:30
Hello World - Message #3 at 2026-02-05T10:31:00
```

## Monitoring

### Check RabbitMQ Management UI

Access the RabbitMQ management interface at: http://10.194.80.166:15672/

- Username: guest
- Password: guest

Navigate to "Queues" to see the `hello-queue` and incoming messages.

## Troubleshooting

### Connection Issues

If the application cannot connect to RabbitMQ:

1. Verify RabbitMQ is running and accessible
2. Check network connectivity to 10.194.80.166
3. Verify credentials are correct
4. Check application logs for detailed error messages

### View Application Logs

Docker:
```bash
docker logs -f hello-rabbitmq-sender
```

Kubernetes:
```bash
kubectl logs -f -l app=hello-rabbitmq-sender
```

## Architecture

- **Spring Boot 3.2.2** - Application framework
- **Spring AMQP** - RabbitMQ integration
- **Spring Boot Actuator** - Health checks and monitoring
- **Lombok** - Reduce boilerplate code
- **Scheduled Tasks** - Send messages every 30 seconds

## Project Structure

```
hello-rabbitmq-sender/
├── src/
│   ├── main/
│   │   ├── java/com/example/hellomq/
│   │   │   ├── HelloRabbitMqSenderApplication.java
│   │   │   ├── config/
│   │   │   │   └── RabbitMQConfig.java
│   │   │   ├── controller/
│   │   │   │   └── HealthController.java
│   │   │   └── service/
│   │   │       └── MessageSenderService.java
│   │   └── resources/
│   │       └── application.properties
├── Dockerfile
├── docker-compose.yaml
├── k8s-deployment.yaml
├── pom.xml
├── build.bat
├── deploy.bat
└── README.md
```

## License

This project is created for demonstration purposes.

