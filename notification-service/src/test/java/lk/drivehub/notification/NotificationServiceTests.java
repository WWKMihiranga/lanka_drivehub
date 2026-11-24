package lk.drivehub.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import io.micrometer.core.instrument.MeterRegistry;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The whole service against real MySQL and RabbitMQ: messages published exactly as the core's
 * OutboxRelay does it are stored once, delivered, and bad ones end up in the dead-letter queue.
 */
@SpringBootTest(properties = { "drivehub.notifications.keep-sent-codes=false", "spring.rabbitmq.listener.simple.retry.max-retries=1",
		"spring.rabbitmq.listener.simple.retry.initial-interval=100ms" })
@Import(NotificationServiceTests.Containers.class)
class NotificationServiceTests {

	@TestConfiguration(proxyBeanMethods = false)
	static class Containers {

		@Bean
		@ServiceConnection
		MySQLContainer mysql() {
			return new MySQLContainer(DockerImageName.parse("mysql:8.4")).withDatabaseName("notifications");
		}

		@Bean
		@ServiceConnection
		RabbitMQContainer rabbit() {
			return new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.2-management-alpine"));
		}
	}

	@Autowired
	RabbitTemplate rabbit;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	MeterRegistry meters;

	private double count(String name) {
		var c = meters.find(name).counter();
		return c == null ? 0 : c.count();
	}

	@Test
	void requestIsStoredAndDelivered() {
		double deliveredBefore = count("drivehub.sms.delivered");
		String id = UUID.randomUUID().toString();
		publish(id, request(id, "+94770000301", "Receipt T-1: Rs 1,500 received. Thank you.", "payment.receipt"));

		assertThat(eventually(() -> status(id), "sent")).isEqualTo("sent");
		assertThat(jdbc.queryForObject("SELECT attempts FROM sms_message WHERE message_id = ?", Integer.class, id)).isEqualTo(1);
		assertThat(count("drivehub.sms.delivered")).as("delivered counter").isGreaterThan(deliveredBefore);
	}

	@Test
	void sameMessagePublishedTwiceIsStoredOnce() throws InterruptedException {
		double duplicatesBefore = count("drivehub.sms.duplicates");
		String id = UUID.randomUUID().toString();
		String body = request(id, "+94770000302", "Lesson booked for tomorrow 09:00.", "lesson.booked");
		publish(id, body);
		publish(id, body);   // what the core does if it dies between publishing and marking the outbox row

		eventually(() -> status(id), "sent");
		Thread.sleep(500);   // give the second copy time to arrive
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sms_message WHERE message_id = ?", Integer.class, id)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT attempts FROM sms_message WHERE message_id = ?", Integer.class, id))
			.as("delivered once, not twice").isEqualTo(1);
		assertThat(count("drivehub.sms.duplicates")).as("duplicate counter").isEqualTo(duplicatesBefore + 1);
	}

	@Test
	void signInCodesAreBlankedOnceSent() {
		String id = UUID.randomUUID().toString();
		publish(id, request(id, "+94770000303", "Your DriveHub sign-in code is 246810", "auth.otp"));

		eventually(() -> status(id), "sent");
		assertThat(jdbc.queryForObject("SELECT text FROM sms_message WHERE message_id = ?", String.class, id)).doesNotContain("246810");
	}

	@Test
	void unprocessableMessagesGoToTheDeadLetterQueue() {
		publish("garbage-1", "this is not json");
		String noPhone = UUID.randomUUID().toString();
		publish(noPhone, request(noPhone, "not-a-phone", "text", "payment.receipt"));

		Message first = rabbit.receive(RabbitTopology.DLQ, 15_000);
		Message second = rabbit.receive(RabbitTopology.DLQ, 15_000);
		assertThat(first).as("first dead letter").isNotNull();
		assertThat(second).as("second dead letter").isNotNull();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sms_message WHERE message_id = ?", Integer.class, noPhone)).isZero();
		assertThat(count("drivehub.sms.rejected")).as("rejected counter").isGreaterThanOrEqualTo(2);
	}

	private void publish(String messageId, String json) {
		MessageProperties props = new MessageProperties();
		props.setMessageId(messageId);
		props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
		rabbit.send(RabbitTopology.EXCHANGE, RabbitTopology.ROUTING_KEY, new Message(json.getBytes(StandardCharsets.UTF_8), props));
	}

	/** Same shape as the core's OutboxRelay (docs/phase3-design.md, section 4), plus an unknown field. */
	private static String request(String id, String phone, String text, String template) {
		return """
				{"messageId":"%s","phone":"%s","text":"%s","template":"%s","locale":"en","kind":"transactional",
				 "schoolId":null,"requestedAt":"%s","addedLaterByTheCore":true}""".formatted(id, phone, text, template, Instant.now());
	}

	private String status(String id) {
		return jdbc.query("SELECT status FROM sms_message WHERE message_id = ?", rs -> rs.next() ? rs.getString(1) : null, id);
	}

	private static <T> T eventually(Supplier<T> value, T expected) {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
		T last = null;
		while (Instant.now().isBefore(deadline)) {
			last = value.get();
			if (expected.equals(last)) {
				return last;
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			}
		}
		return last;
	}
}
