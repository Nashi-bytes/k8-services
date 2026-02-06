@echo off
echo Deploying Hello RabbitMQ Sender to Kubernetes...
echo.

echo Applying Kubernetes configurations...
kubectl apply -f k8s-deployment.yaml

if %ERRORLEVEL% NEQ 0 (
    echo Deployment failed!
    exit /b 1
)

echo.
echo Deployment completed successfully!
echo.
echo Checking deployment status...
kubectl get pods -l app=hello-rabbitmq-sender
echo.
echo To view logs, run:
echo kubectl logs -f -l app=hello-rabbitmq-sender

