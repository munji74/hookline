package com.hookline.messaging;

import com.hookline.config.HooklineDeliveryProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class WebhookDeliveryPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final HooklineDeliveryProperties properties;

    public WebhookDeliveryPublisher(RabbitTemplate rabbitTemplate, HooklineDeliveryProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    public void publishDelivery(DeliveryJob job) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EVENTS_EXCHANGE,
                RabbitMqConfig.DELIVERY_ROUTING_KEY,
                job
        );
    }

    public void publishRetry(DeliveryJob nextAttemptJob) {
        int retryLevels = properties.retryDelaysMs().size();
        int level = Math.max(1, Math.min(nextAttemptJob.attemptNumber() - 1, retryLevels));
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EVENTS_EXCHANGE,
                RabbitMqConfig.RETRY_ROUTING_KEY_PREFIX + level,
                nextAttemptJob
        );
    }

    public void publishToDlq(DeliveryJob job) {
        rabbitTemplate.convertAndSend(
                RabbitMqConfig.DLX_EXCHANGE,
                RabbitMqConfig.DLQ_ROUTING_KEY,
                job
        );
    }
}
