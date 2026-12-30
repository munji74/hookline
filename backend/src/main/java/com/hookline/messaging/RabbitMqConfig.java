package com.hookline.messaging;

import com.hookline.config.HooklineDeliveryProperties;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Configuration
public class RabbitMqConfig {

    public static final String EVENTS_EXCHANGE = "hookline.events.exchange";
    public static final String DELIVERY_QUEUE = "hookline.delivery.queue";
    public static final String DELIVERY_ROUTING_KEY = "delivery";

    public static final String DLX_EXCHANGE = "hookline.dlx";
    public static final String DLQ_QUEUE = "hookline.dlq";
    public static final String DLQ_ROUTING_KEY = "dlq";

    public static final String RETRY_QUEUE_PREFIX = "hookline.retry.";
    public static final String RETRY_ROUTING_KEY_PREFIX = "retry.";

    @Bean
    public DirectExchange eventsExchange() {
        return new DirectExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue deliveryQueue() {
        return QueueBuilder.durable(DELIVERY_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DLQ_ROUTING_KEY)
                .build();
    }

    @Bean
    public Binding deliveryBinding(Queue deliveryQueue, DirectExchange eventsExchange) {
        return BindingBuilder.bind(deliveryQueue).to(eventsExchange).with(DELIVERY_ROUTING_KEY);
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DLQ_QUEUE).build();
    }

    @Bean
    public Binding deadLetterBinding(Queue deadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(DLQ_ROUTING_KEY);
    }

    @Bean
    public Declarables retryDeclarables(DirectExchange eventsExchange, HooklineDeliveryProperties properties) {
        List<Declarable> declarables = new ArrayList<>();
        List<Long> delays = properties.retryDelaysMs();

        for (int i = 0; i < delays.size(); i++) {
            int level = i + 1;
            long ttlMs = delays.get(i);

            Queue retryQueue = QueueBuilder.durable(RETRY_QUEUE_PREFIX + level)
                    .withArgument("x-message-ttl", ttlMs)
                    .withArgument("x-dead-letter-exchange", EVENTS_EXCHANGE)
                    .withArgument("x-dead-letter-routing-key", DELIVERY_ROUTING_KEY)
                    .build();

            Binding retryBinding = BindingBuilder.bind(retryQueue)
                    .to(eventsExchange)
                    .with(RETRY_ROUTING_KEY_PREFIX + level);

            declarables.add(retryQueue);
            declarables.add(retryBinding);
        }

        return new Declarables(declarables);
    }

    @Bean
    public MessageConverter jacksonJsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    @Bean
    public RestClient webhookRestClient(HooklineDeliveryProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.connectTimeoutMs()))
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(properties.readTimeoutMs()));

        return RestClient.builder()
                .requestFactory(requestFactory)
                .build();
    }
}
