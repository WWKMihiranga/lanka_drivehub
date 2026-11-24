package lk.drivehub.tenancy.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.BaseEntity;
import lk.drivehub.tenancy.SchoolView;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "school")
class School extends BaseEntity {

	@Column(nullable = false, length = 80)
	private String slug;

	@Column(nullable = false, length = 160)
	private String name;

	@Column(nullable = false, length = 200)
	private String tagline;

	@JdbcTypeCode(SqlTypes.LONGVARCHAR)
	private String about;

	@Column(nullable = false, length = 80)
	private String town;

	@Column(nullable = false, length = 80)
	private String district;

	@Column(name = "dmt_reg", nullable = false, length = 40)
	private String dmtReg;

	@Column(nullable = false)
	private boolean verified;

	@Column(nullable = false, length = 20)
	private String status;

	@Column(nullable = false, precision = 2, scale = 1)
	private BigDecimal rating;

	@Column(name = "review_count", nullable = false)
	private int reviewCount;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "pass_rate", nullable = false)
	private int passRate;

	@JdbcTypeCode(SqlTypes.TINYINT)
	@Column(name = "years_active", nullable = false)
	private int yearsActive;

	@Column(name = "female_instructors", nullable = false)
	private boolean femaleInstructors;

	@Column(nullable = false, length = 20)
	private String phone;

	@Column(nullable = false, length = 3)
	private String monogram;

	@JdbcTypeCode(SqlTypes.SMALLINT)
	@Column(nullable = false)
	private int hue;

	@Column(name = "plan_id", nullable = false)
	private UUID planId;

	@Column(name = "applied_at")
	private Instant appliedAt;

	@Column(name = "approved_at")
	private Instant approvedAt;

	@ElementCollection
	@CollectionTable(name = "school_language", joinColumns = @JoinColumn(name = "school_id"))
	@OrderColumn(name = "sort")
	@Column(name = "locale", length = 2)
	private List<String> languages = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "school_class", joinColumns = @JoinColumn(name = "school_id"))
	@Column(name = "cls", length = 3)
	@Enumerated(EnumType.STRING)
	@OrderColumn(name = "sort")
	private List<VehicleClass> classes = new ArrayList<>();

	@ElementCollection
	@CollectionTable(name = "school_photo", joinColumns = @JoinColumn(name = "school_id"))
	@OrderBy("sort")
	private List<Photo> photos = new ArrayList<>();

	protected School() {
	}

	/** A new application: pending, unverified, no ratings yet. */
	School(String slug, String name, String town, String district, String dmtReg, String phone, String monogram, int hue, UUID planId,
			List<String> languages, Instant appliedAt) {
		this.slug = slug;
		this.name = name;
		this.tagline = "";
		this.town = town;
		this.district = district;
		this.dmtReg = dmtReg;
		this.status = "pending";
		this.rating = BigDecimal.ZERO;
		this.phone = phone;
		this.monogram = monogram;
		this.hue = hue;
		this.planId = planId;
		this.languages = new ArrayList<>(languages);
		this.appliedAt = appliedAt;
	}

	void setTagline(String tagline) {
		this.tagline = tagline;
	}

	void setPassRate(int passRate) {
		this.passRate = passRate;
	}

	void setRating(BigDecimal rating, int reviewCount) {
		this.rating = rating;
		this.reviewCount = reviewCount;
	}

	/** Settings page "Public profile". Each argument null = unchanged. */
	void updateProfile(String about, String phone, List<String> languages, List<String> photoKeys, Integer yearsActive) {
		if (about != null) {
			this.about = about;
		}
		if (phone != null) {
			this.phone = phone;
		}
		// New collection instances: Hibernate then rewrites the rows instead of renumbering them in
		// place, which would briefly duplicate (school_id, locale) when the order changes.
		if (languages != null) {
			this.languages = new ArrayList<>(languages);
		}
		if (photoKeys != null) {
			List<Photo> next = new ArrayList<>();
			for (int i = 0; i < photoKeys.size(); i++) {
				next.add(new Photo(i, photoKeys.get(i)));
			}
			this.photos = next;
		}
		if (yearsActive != null) {
			this.yearsActive = yearsActive;
		}
	}

	String status() {
		return status;
	}

	void changeStatus(String newStatus, Instant now) {
		if ("active".equals(newStatus)) {
			verified = true;
			if (approvedAt == null) {
				approvedAt = now;
			}
		}
		status = newStatus;
	}

	SchoolView toView() {
		return new SchoolView(getId(), slug, name, tagline, about, town, district, dmtReg, verified, status, rating, reviewCount,
				passRate, yearsActive, List.copyOf(languages), List.copyOf(classes), femaleInstructors, phone, monogram, hue,
				photos.stream().map(Photo::key).toList(), planId, appliedAt, approvedAt);
	}

	@Embeddable
	static class Photo {

		@JdbcTypeCode(SqlTypes.TINYINT)
		@Column(nullable = false)
		private int sort;

		@Column(name = "photo_key", nullable = false, length = 60)
		private String key;

		protected Photo() {
		}

		Photo(int sort, String key) {
			this.sort = sort;
			this.key = key;
		}

		String key() {
			return key;
		}
	}
}
