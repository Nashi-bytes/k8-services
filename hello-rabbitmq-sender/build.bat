@echo off
echo Building Hello RabbitMQ Sender Application...
echo.

echo Step 1: Building with Maven...
call mvn clean package -DskipTests
if %ERRORLEVEL% NEQ 0 (
    echo Maven build failed!
    exit /b 1
)

echo.
echo Step 2: Building Docker image...
docker build -t hello-rabbitmq-sender:1.0.0 .
if %ERRORLEVEL% NEQ 0 (
    echo Docker build failed!
    exit /b 1
)

echo.
echo Build completed successfully!
echo Docker image: hello-rabbitmq-sender:1.0.0

