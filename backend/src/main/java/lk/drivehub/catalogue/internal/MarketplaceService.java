package lk.drivehub.catalogue.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lk.drivehub.catalogue.internal.PublicDtos.ClassStats;
import lk.drivehub.catalogue.internal.PublicDtos.Pin;
import lk.drivehub.catalogue.internal.PublicDtos.PublicBranch;
import lk.drivehub.catalogue.internal.PublicDtos.PublicInstructorDto;
import lk.drivehub.catalogue.internal.PublicDtos.PublicPackage;
import lk.drivehub.catalogue.internal.PublicDtos.PublicReview;
import lk.drivehub.catalogue.internal.PublicDtos.PublicSchool;
import lk.drivehub.catalogue.internal.PublicDtos.PublicStats;
import lk.drivehub.catalogue.internal.PublicDtos.SchoolProfile;
import lk.drivehub.instructors.InstructorDirectory;
import lk.drivehub.platform.PlanDirectory;
import lk.drivehub.shared.domain.Money;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.tenancy.BranchView;
import lk.drivehub.tenancy.SchoolDirectory;
import lk.drivehub.tenancy.SchoolView;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the public marketplace from tenancy (schools, branches), instructors and this
 * module's packages and reviews. Only {@code active} schools and visible packages are shown.
 */
@Service
@Transactional(readOnly = true)
class MarketplaceService {

	enum Sort {
		/** Oldest on the platform first (the order the home page uses). */
		FEATURED, RATING, PASS, PRICE
	}

	record Filter(VehicleClass cls, String town, String lang, boolean female, Sort sort) {

		static Filter none() {
			return new Filter(null, null, null, false, Sort.FEATURED);
		}
	}

	private final SchoolDirectory schools;
	private final InstructorDirectory instructors;
	private final PlanDirectory plans;
	private final TrainingPackageRepository packages;
	private final ReviewRepository reviews;
	private final TownRepository towns;

	MarketplaceService(SchoolDirectory schools, InstructorDirectory instructors, PlanDirectory plans,
			TrainingPackageRepository packages, ReviewRepository reviews, TownRepository towns) {
		this.schools = schools;
		this.instructors = instructors;
		this.plans = plans;
		this.packages = packages;
		this.reviews = reviews;
		this.towns = towns;
	}

	List<PublicSchool> search(Filter f) {
		List<PublicSchool> list = new ArrayList<>(listed(schools.activeSchools()));
		list.removeIf(s -> f.cls() != null && !s.classes().contains(f.cls()));
		list.removeIf(s -> f.lang() != null && !s.languages().contains(f.lang()));
		list.removeIf(s -> f.female() && !s.femaleInstructors());
		list.removeIf(s -> f.town() != null && !s.serviceTowns().contains(f.town()));
		String priceKey = f.cls() == null ? "all" : f.cls().name();
		// List.sort is stable, so ties keep the featured order, as the frontend's Array.sort does.
		switch (f.sort()) {
			case RATING -> list.sort(Comparator.comparingDouble(PublicSchool::rating).reversed());
			case PASS -> list.sort(Comparator.comparingInt(PublicSchool::passRate).reversed());
			case PRICE -> list.sort(Comparator.comparing(s -> s.fromPrice().getOrDefault(priceKey, BigDecimal.ZERO)));
			case FEATURED -> {
			}
		}
		return list;
	}

	Optional<SchoolProfile> profile(String slug) {
		return schools.activeBySlug(slug).map(school -> {
			var ids = List.of(school.id());
			var branches = schools.branchesOf(ids);
			var pkgs = packages.findBySchoolIdInAndVisibleTrueOrderBySortAscIdAsc(ids);
			var publicSchool = toPublic(school, branches, pkgs, areas(), plans.codesById());
			var staff = instructors.publicProfilesOf(school.id()).stream()
				.map(i -> new PublicInstructorDto(i.id(), i.schoolId(), i.branchId(), i.name(), i.gender(), i.languages(), i.classes(),
						i.rating().doubleValue(), i.years()))
				.toList();
			return new SchoolProfile(publicSchool, branches.stream().map(MarketplaceService::toPublic).toList(), staff,
					pkgs.stream().map(MarketplaceService::toPublic).toList());
		});
	}

	Optional<List<PublicReview>> reviewsOf(String slug, VehicleClass cls) {
		return schools.activeBySlug(slug).map(school -> reviews.publishedFor(school.id()).stream()
			.filter(r -> cls == null || r.cls() == cls)
			.map(r -> toPublic(r, null))
			.toList());
	}

	List<PublicReview> featuredReviews(int limit) {
		Map<UUID, String> names = schools.activeSchools().stream().collect(Collectors.toMap(SchoolView::id, SchoolView::name));
		if (names.isEmpty()) {
			return List.of();
		}
		return reviews.latestPublished(names.keySet(), Limit.of(limit)).stream()
			.map(r -> toPublic(r, names.get(r.schoolId())))
			.toList();
	}

	PublicStats stats() {
		List<SchoolView> active = schools.activeSchools();
		var ids = active.stream().map(SchoolView::id).toList();
		List<TrainingPackage> pkgs = ids.isEmpty() ? List.of() : packages.findBySchoolIdInAndVisibleTrueOrderBySortAscIdAsc(ids);
		int avgPass = (int) Math.round(active.stream().mapToInt(SchoolView::passRate).average().orElse(0));
		Map<VehicleClass, ClassStats> byClass = new EnumMap<>(VehicleClass.class);
		for (VehicleClass c : VehicleClass.values()) {
			var ofClass = pkgs.stream().filter(p -> p.cls() == c).toList();
			byClass.put(c, new ClassStats(ofClass.size(), minPrice(ofClass, "manual"), minPrice(ofClass, "auto"),
					(int) Math.round(ofClass.stream().mapToInt(TrainingPackage::durationWeeks).average().orElse(0)),
					(int) Math.round(ofClass.stream().mapToInt(TrainingPackage::lessons).average().orElse(0))));
		}
		BigDecimal carFrom = pkgs.stream().filter(p -> p.cls() == VehicleClass.B).map(TrainingPackage::price)
			.min(Comparator.naturalOrder()).map(Money::forJson).orElse(null);
		return new PublicStats(active.size(), avgPass, carFrom, byClass);
	}

	/* ------------------------------------------------------------------ */

	private List<PublicSchool> listed(List<SchoolView> active) {
		var ids = active.stream().map(SchoolView::id).toList();
		Map<UUID, List<BranchView>> branchesBySchool = schools.branchesOf(ids).stream()
			.collect(Collectors.groupingBy(BranchView::schoolId, LinkedHashMap::new, Collectors.toList()));
		Map<UUID, List<TrainingPackage>> pkgsBySchool = (ids.isEmpty() ? List.<TrainingPackage>of()
				: packages.findBySchoolIdInAndVisibleTrueOrderBySortAscIdAsc(ids)).stream()
			.collect(Collectors.groupingBy(TrainingPackage::schoolId));
		Map<String, String> areas = areas();
		Map<UUID, String> planCodes = plans.codesById();
		return active.stream()
			.map(s -> toPublic(s, branchesBySchool.getOrDefault(s.id(), List.of()), pkgsBySchool.getOrDefault(s.id(), List.of()), areas,
					planCodes))
			.toList();
	}

	private Map<String, String> areas() {
		return towns.findAll().stream().collect(Collectors.toMap(Town::name, Town::area));
	}

	private PublicSchool toPublic(SchoolView s, List<BranchView> branches, List<TrainingPackage> pkgs, Map<String, String> areaOfTown,
			Map<UUID, String> planCodes) {
		Map<String, BigDecimal> fromPrice = new LinkedHashMap<>();
		pkgs.stream().map(TrainingPackage::price).min(Comparator.naturalOrder()).ifPresent(p -> fromPrice.put("all", Money.forJson(p)));
		pkgs.stream().collect(Collectors.groupingBy(TrainingPackage::cls, () -> new EnumMap<>(VehicleClass.class),
				Collectors.mapping(TrainingPackage::price, Collectors.minBy(Comparator.naturalOrder()))))
			.forEach((c, p) -> p.ifPresent(v -> fromPrice.put(c.name(), Money.forJson(v))));
		Pin pin = branches.isEmpty() ? null : new Pin(branches.get(0).lat().doubleValue(), branches.get(0).lon().doubleValue());
		Set<String> serviceTowns = new LinkedHashSet<>();
		serviceTowns.add(s.town());
		branches.forEach(b -> serviceTowns.add(b.town()));
		String area = areaOfTown.get(s.town());
		if (area != null) {
			areaOfTown.entrySet().stream().filter(e -> e.getValue().equals(area)).map(Map.Entry::getKey).sorted()
				.forEach(serviceTowns::add);
		}
		String plan = planCodes.get(s.planId());
		// What learners can actually book: classes with a visible package (the school's own order first),
		// and "female instructors" only while one is on the roster. Never out of step with the Packages
		// and Instructors pages.
		Set<VehicleClass> offered = pkgs.stream().map(TrainingPackage::cls).collect(Collectors.toCollection(LinkedHashSet::new));
		List<VehicleClass> classes = new ArrayList<>(s.classes().stream().filter(offered::contains).toList());
		offered.stream().filter(c -> !classes.contains(c)).forEach(classes::add);
		boolean female = instructors.publicProfilesOf(s.id()).stream().anyMatch(i -> "female".equals(i.gender()));
		return new PublicSchool(s.id(), s.slug(), s.name(), s.tagline(), s.about(), s.town(), s.district(), s.dmtReg(), s.verified(),
				s.status(), s.rating().doubleValue(), s.reviewCount(), s.passRate(), s.yearsActive(), s.languages(), List.copyOf(classes),
				female, s.phone(), s.monogram(), s.hue(), s.photos(), plan, s.appliedAt(), fromPrice, pin,
				List.copyOf(serviceTowns));
	}

	private static BigDecimal minPrice(List<TrainingPackage> pkgs, String transmission) {
		return pkgs.stream().filter(p -> p.transmission().equals(transmission)).map(TrainingPackage::price)
			.min(Comparator.naturalOrder()).map(Money::forJson).orElse(null);
	}

	private static PublicBranch toPublic(BranchView b) {
		return new PublicBranch(b.id(), b.schoolId(), b.name(), b.address(), b.town(), b.lat().doubleValue(), b.lon().doubleValue(),
				b.hours());
	}

	private static PublicPackage toPublic(TrainingPackage p) {
		return new PublicPackage(p.getId(), p.schoolId(), p.cls(), p.name(), p.transmission(), p.lessons(), p.theoryHours(),
				p.durationWeeks(), Money.forJson(p.price()), p.instalments(), p.trialVehicle(), p.popular());
	}

	private static PublicReview toPublic(Review r, String schoolName) {
		return new PublicReview(r.getId(), r.schoolId(), r.author(), r.town(), r.rating(), r.body(), r.getCreatedAt(), r.cls(),
				schoolName);
	}
}
