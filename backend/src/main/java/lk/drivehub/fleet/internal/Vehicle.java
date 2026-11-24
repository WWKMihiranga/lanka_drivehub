package lk.drivehub.fleet.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import lk.drivehub.fleet.VehicleView;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.persistence.BaseEntity;

@Entity
@Table(name = "vehicle")
class Vehicle extends BaseEntity {

	@Column(name = "school_id", nullable = false)
	private UUID schoolId;

	@Column(name = "branch_id", nullable = false)
	private UUID branchId;

	@Column(nullable = false, length = 20)
	private String reg;

	@Column(nullable = false, length = 80)
	private String model;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 3)
	private VehicleClass cls;

	@Column(nullable = false, length = 6)
	private String transmission;

	@Column(nullable = false, length = 20)
	private String status;

	@ElementCollection
	@CollectionTable(name = "vehicle_document", joinColumns = @JoinColumn(name = "vehicle_id"))
	@MapKeyColumn(name = "doc_type", length = 20)
	private Map<String, Document> documents = new HashMap<>();

	protected Vehicle() {
	}

	Vehicle(UUID schoolId, Details d, Instant now) {
		this.schoolId = schoolId;
		this.status = "active";
		update(d, now);
	}

	/** Vehicles page "Add vehicle" / "Edit": details and the three document expiry dates. */
	void update(Details d, Instant now) {
		this.branchId = d.branchId();
		this.reg = d.reg();
		this.model = d.model();
		this.cls = d.cls();
		this.transmission = d.transmission();
		document("revenue", d.revenueExpiry(), now);
		document("insurance", d.insuranceExpiry(), now);
		document("emission", d.emissionExpiry(), now);
	}

	private void document(String type, LocalDate expiry, Instant now) {
		Document current = documents.get(type);
		if (current == null) {
			documents.put(type, new Document(expiry, now));
		}
		else if (!current.expiry.equals(expiry)) {
			current.expiry = expiry;
			current.updatedAt = now;
		}
	}

	UUID schoolId() {
		return schoolId;
	}

	String status() {
		return status;
	}

	void setStatus(String status) {
		this.status = status;
	}

	VehicleView toView() {
		return new VehicleView(getId(), schoolId, branchId, reg, model, cls, transmission, expiry("revenue"), expiry("insurance"),
				expiry("emission"), status);
	}

	private LocalDate expiry(String type) {
		Document d = documents.get(type);
		return d == null ? null : d.expiry;
	}

	@Embeddable
	static class Document {

		@Column(nullable = false)
		private LocalDate expiry;

		@Column(name = "file_ref", length = 200)
		private String fileRef;

		@Column(name = "updated_at", nullable = false)
		private Instant updatedAt;

		protected Document() {
		}

		Document(LocalDate expiry, Instant updatedAt) {
			this.expiry = expiry;
			this.updatedAt = updatedAt;
		}
	}

	/** Checked and normalised by {@link FleetService} before it reaches the entity. */
	record Details(UUID branchId, String reg, String model, VehicleClass cls, String transmission, LocalDate revenueExpiry,
			LocalDate insuranceExpiry, LocalDate emissionExpiry) {
	}
}
