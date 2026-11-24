package lk.drivehub.catalogue.internal;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.BaseEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "review")
class Review extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "enrolment_id")
	private UUID enrolmentId;

	/** {@code platform} (from an enrolment) or {@code imported} (carried over when the school joined). */
	@Column(nullable = false, length = 10)
	private String source;

	@Column(nullable = false, length = 60)
	private String author;

	@Column(nullable = false, length = 80)
	private String town;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(nullable = false)
	private int rating;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	@Column(nullable = false)
	private String body;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private VehicleClass cls;

	@Column(nullable = false, length = 20)
	private String status;

	protected Review() {
	}

	Review(UUID schoolId, UUID enrolmentId, String author, String town, int rating, String body, VehicleClass cls) {
		this.schoolId = schoolId;
		this.enrolmentId = enrolmentId;
		this.source = "platform";
		this.author = author;
		this.town = town == null ? "" : town;
		this.rating = rating;
		this.body = body;
		this.cls = cls;
		this.status = "published";
	}

	lk.drivehub.catalogue.Reviews.ReviewView toView() {
		return new lk.drivehub.catalogue.Reviews.ReviewView(getId(), schoolId, enrolmentId, author, town, rating, body, getCreatedAt(), cls);
	}

	UUID schoolId() {
		return schoolId;
	}

	String author() {
		return author;
	}

	String town() {
		return town;
	}

	int rating() {
		return rating;
	}

	String body() {
		return body;
	}

	VehicleClass cls() {
		return cls;
	}
}
