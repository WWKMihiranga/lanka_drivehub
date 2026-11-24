package lk.drivehub.notifications.internal;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ objects the core owns (broker mode only). The core owns the exchange it publishes to;
 * consumers own their queues and bind them to it (notification-service declares
 * {@code notification-service.sms}). RabbitAdmin declares this on the first connection; declaring
 * an existing exchange with the same settings is a no-op.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "drivehub.notifications.delivery", havingValue = "broker")
class BrokerConfig {

	@Bean
	TopicExchange notificationsExchange() {
		return new TopicExchange(OutboxRelay.EXCHANGE, true, false);   // durable: survives a broker restart
	}
}
