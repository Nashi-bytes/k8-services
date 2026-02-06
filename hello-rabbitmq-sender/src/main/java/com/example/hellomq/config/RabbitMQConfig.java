package com.example.hellomq.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    @Value("${rabbitmq.queue.name:k8s-events-queue}")
    private String queueName;

    @Value("${rabbitmq.dlq.name:k8s-events-dlq}")
    private String dlqName;

    @Value("${rabbitmq.exchange.name:k8s-events-exchange}")
    private String exchangeName;

    @Value("${rabbitmq.routing.key:k8s.events}")
    private String routingKey;

    @Value("${rabbitmq.routing.key.session:k8s.session.events}")
    private String sessionRoutingKey;

    // Main Exchange
    @Bean
    public DirectExchange exchange() {
        return new DirectExchange(exchangeName);
    }

    // DLQ Exchange
    @Bean
    public DirectExchange dlqExchange() {
        return new DirectExchange(exchangeName + ".dlq");
    }

    // Main Queue with DLQ configuration
    @Bean
    public Queue queue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", exchangeName + ".dlq");
        args.put("x-dead-letter-routing-key", routingKey + ".dlq");
        return new Queue(queueName, true, false, false, args);
    }

    // Session Queue with DLQ configuration
    @Bean
    public Queue sessionQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", exchangeName + ".dlq");
        args.put("x-dead-letter-routing-key", sessionRoutingKey + ".dlq");
        return new Queue("k8s-session-events-queue", true, false, false, args);
    }

    // Dead Letter Queue
    @Bean
    public Queue dlq() {
        return new Queue(dlqName, true);
    }

    // Binding for main queue
    @Bean
    public Binding binding(Queue queue, DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(routingKey);
    }

    // Binding for session queue
    @Bean
    public Binding sessionBinding() {
        return BindingBuilder.bind(sessionQueue()).to(exchange()).with(sessionRoutingKey);
    }

    // Binding for DLQ
    @Bean
    public Binding dlqBinding(Queue dlq, DirectExchange dlqExchange) {
        return BindingBuilder.bind(dlq).to(dlqExchange).with(routingKey + ".dlq");
    }

    // Binding for session DLQ
    @Bean
    public Binding sessionDlqBinding(Queue dlq, DirectExchange dlqExchange) {
        return BindingBuilder.bind(dlq).to(dlqExchange).with(sessionRoutingKey + ".dlq");
    }

    @Bean
    public MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        // Optimize connection factory for lower thread usage
        if (connectionFactory instanceof CachingConnectionFactory) {
            CachingConnectionFactory cachingFactory = (CachingConnectionFactory) connectionFactory;
            cachingFactory.setChannelCacheSize(5); // Reduce from default 25
            cachingFactory.setConnectionLimit(1); // Single connection
        }

        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMessageConverter(messageConverter());
        return rabbitTemplate;
    }
}
