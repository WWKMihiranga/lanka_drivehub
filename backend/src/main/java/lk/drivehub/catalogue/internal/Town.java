package lk.drivehub.catalogue.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Reference data: a town learners search by, and the area used for "near" matches. */
@Entity
@Table(name = "town")
class Town {

	@Id
	@Column(length = 80)
	private String name;

	@Column(nullable = false, length = 80)
	private String district;

	@Column(nullable = false, length = 40)
	private String area;

	@Column(nullable = false)
	private boolean searchable;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(nullable = false)
	private int sort;

	protected Town() {
	}

	String name() {
		return name;
	}

	String area() {
		return area;
	}
}
