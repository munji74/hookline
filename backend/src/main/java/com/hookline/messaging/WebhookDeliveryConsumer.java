package com.hookline.messaging;

import com.hookline.service.WebhookDeliveryService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class WebhookDeliveryConsumer {

    private final WebhookDeliveryService webhookDeliveryService;

    public WebhookDeliveryConsumer(WebhookDeliveryService webhookDeliveryService) {
        this.webhookDeliveryService = webhookDeliveryService;
    }

    @RabbitListener(queues = RabbitMqConfig.DELIVERY_QUEUE)
    public void onDeliveryJob(DeliveryJob job) {
        webhookDeliveryService.deliver(job);
    }
}
