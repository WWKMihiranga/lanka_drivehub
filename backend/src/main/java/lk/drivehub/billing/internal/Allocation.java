package lk.drivehub.billing.internal;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** How much of a payment went to an instalment. */
@Entity
@Table(name = "payment_allocation")
class Allocation {

	@EmbeddedId
	private Key key;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	protected Allocation() {
	}

	Allocation(UUID paymentId, UUID instalmentId, BigDecimal amount) {
		this.key = new Key(paymentId, instalmentId);
		this.amount = amount;
	}

	UUID instalmentId() {
		return key.instalmentId;
	}

	BigDecimal amount() {
		return amount;
	}

	@Embeddable
	static class Key implements Serializable {

		@Column(name = "payment_id")
		private UUID paymentId;

		@Column(name = "instalment_id")
		private UUID instalmentId;

		protected Key() {
		}

		Key(UUID paymentId, UUID instalmentId) {
			this.paymentId = paymentId;
			this.instalmentId = instalmentId;
		}

		@Override
		public boolean equals(Object o) {
			return o instanceof Key k && k.paymentId.equals(paymentId) && k.instalmentId.equals(instalmentId);
		}

		@Override
		public int hashCode() {
			return paymentId.hashCode() * 31 + instalmentId.hashCode();
		}
	}
}
