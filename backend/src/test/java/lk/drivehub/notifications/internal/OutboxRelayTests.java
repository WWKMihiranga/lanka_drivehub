package lk.drivehub.notifications.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import lk.drivehub.TestcontainersConfiguration;
import lk.drivehub.notifications.Notifier;
import lk.drivehub.notifications.Sms;
import lk.drivehub.shared.persistence.UuidBytes;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import tools.jackson.databind.json.JsonMapper;

/**
 * Broker mode (drivehub.notifications.delivery=broker) against a real RabbitMQ: the outbox row is
 * published with the contract from docs/phase3-design.md, and a message nobody can receive is
 * not marked as sent.
 */
@SpringBootTest(properties = { "drivehub.notifications.delivery=broker", "drivehub.notifications.poll-interval=1h" })
@Import({ TestcontainersConfiguration.class, OutboxRelayTests.Broker.class })
@ActiveProfiles("test")
class OutboxRelayTests {

	static final String QUEUE = "test.sms";

	@TestConfiguration(proxyBeanMethods = false)
	static class Broker {

		@Bean
		@ServiceConnection
		RabbitMQContainer rabbitContainer() {
			return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.2-management-alpine"));
		}
	}

	@Autowired
	Notifier notifier;
	@Autowired
	OutboxRelay relay;
	@Autowired
	RabbitTemplate rabbit;
	@Autowired
	AmqpAdmin admin;
	@Autowired
	TopicExchange exchange;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	JsonMapper json;

	@Test
	void queuedRowIsPublishedWithTheContractAndMarkedSent() {
		Queue queue = new Queue(QUEUE, false);
		admin.declareQueue(queue);
		admin.declareBinding(BindingBuilder.bind(queue).to(exchange).with(OutboxRelay.ROUTING_KEY));
		try {
			Sms m = Sms.to("+94770000201", "payment.receipt").param("ref", "T-9").param("amount", new BigDecimal("2500"))
				.param("school", "Relay School").dedupe("relay-test:1");
			assertThat(notifier.sms(m)).isEqualTo(Notifier.Outcome.QUEUED);

			relay.relay(Instant.now().plusSeconds(1));

			Message received = rabbit.receive(QUEUE, 5_000);
			assertThat(received).as("message on the queue").isNotNull();
			Map<?, ?> body = json.readValue(received.getBody(), Map.class);
			String outboxId = UuidBytes.from(jdbc.queryForObject("SELECT id FROM notification_outbox WHERE dedupe_key = 'relay-test:1'",
					byte[].class)).toString();
			assertThat(body.get("messageId")).isEqualTo(outboxId);
			assertThat(received.getMessageProperties().getMessageId()).isEqualTo(outboxId);
			assertThat(body.get("phone")).isEqualTo("+94770000201");
			assertThat(body.get("text")).isEqualTo("Receipt T-9: Rs 2,500 received by Relay School. Thank you.");
			assertThat(body.get("kind")).isEqualTo("transactional");
			assertThat(jdbc.queryForObject("SELECT status FROM notification_outbox WHERE dedupe_key = 'relay-test:1'", String.class))
				.isEqualTo("sent");
		}
		finally {
			admin.deleteQueue(QUEUE);
		}
	}

	@Test
	void unroutableMessageStaysQueuedForTheNextPoll() {
		admin.deleteQueue(QUEUE);   // no consumer queue bound: like notification-service never having started
		Sms m = Sms.to("+94770000202", "payment.receipt").param("ref", "T-10").param("amount", new BigDecimal("100"))
			.param("school", "Relay School").dedupe("relay-test:2");
		assertThat(notifier.sms(m)).isEqualTo(Notifier.Outcome.QUEUED);

		relay.relay(Instant.now().plusSeconds(1));

		Map<String, Object> row = jdbc.queryForMap("SELECT status, attempts, last_error FROM notification_outbox WHERE dedupe_key = 'relay-test:2'");
		assertThat(row.get("status")).isEqualTo("queued");
		assertThat(((Number) row.get("attempts")).intValue()).as("a broker problem must not use up delivery attempts").isZero();
		assertThat((String) row.get("last_error")).contains("unroutable");
	}
}
