package lk.drivehub.notification;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The RabbitMQ objects this service needs. RabbitAdmin declares them when the app connects;
 * re-declaring an existing object with the same settings is a no-op, so every pod can do it.
 *
 * <pre>
 *  exchange drivehub.notifications (topic, owned by the core, declared here too so start order doesn't matter)
 *      └─ sms.requested ─▶ queue notification-service.sms (quorum)
 *                              └─ rejected / failed for good ─▶ queue notification-service.sms.dlq
 * </pre>
 */
@Configuration(proxyBeanMethods = false)
class RabbitTopology {

	static final String EXCHANGE = "drivehub.notifications";
	static final String ROUTING_KEY = "sms.requested";
	static final String QUEUE = "notification-service.sms";
	static final String DLQ = QUEUE + ".dlq";

	@Bean
	TopicExchange notificationsExchange() {
		return new TopicExchange(EXCHANGE, true, false);   // must match the core's declaration exactly
	}

	/**
	 * A quorum queue: replicated, written to disk, the recommended durable queue type in RabbitMQ 4.
	 * Messages the listener rejects are dead-lettered (sent via the default exchange "" to the DLQ)
	 * instead of being dropped or redelivered forever.
	 */
	@Bean
	Queue smsQueue() {
		return QueueBuilder.durable(QUEUE).quorum().deadLetterExchange("").deadLetterRoutingKey(DLQ).build();
	}

	/** Parking place for messages that couldn't be processed. A human looks at them (management UI). */
	@Bean
	Queue smsDeadLetterQueue() {
		return QueueBuilder.durable(DLQ).quorum().build();
	}

	@Bean
	Binding smsBinding(Queue smsQueue, TopicExchange notificationsExchange) {
		return BindingBuilder.bind(smsQueue).to(notificationsExchange).with(ROUTING_KEY);
	}
}
