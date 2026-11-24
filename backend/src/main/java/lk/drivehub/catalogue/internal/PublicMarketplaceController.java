package lk.drivehub.catalogue.internal;

import java.util.List;
import java.util.Locale;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lk.drivehub.catalogue.internal.MarketplaceService.Filter;
import lk.drivehub.catalogue.internal.MarketplaceService.Sort;
import lk.drivehub.catalogue.internal.PublicDtos.PublicReview;
import lk.drivehub.catalogue.internal.PublicDtos.PublicSchool;
import lk.drivehub.catalogue.internal.PublicDtos.PublicStats;
import lk.drivehub.catalogue.internal.PublicDtos.SchoolProfile;
import lk.drivehub.shared.domain.VehicleClass;
import lk.drivehub.shared.error.InvalidParameterException;
import lk.drivehub.shared.error.NotFoundException;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Marketplace endpoints for visitors (no sign-in). */
@Tag(name = "Public")
@RestController
@Validated
class PublicMarketplaceController {

	private static final CacheControl SHORT = CacheControl.maxAge(java.time.Duration.ofSeconds(60)).cachePublic();

	private final MarketplaceService marketplace;

	PublicMarketplaceController(MarketplaceService marketplace) {
		this.marketplace = marketplace;
	}

	@Operation(summary = "Listed schools, optionally filtered and sorted",
			description = "With no parameters this returns every listed school in featured order, which is what the "
					+ "search page loads and then filters in the browser.")
	@GetMapping("/public/schools")
	ResponseEntity<List<PublicSchool>> schools(
			@Parameter(description = "A, B, B1 or C") @RequestParam(required = false) String cls,
			@RequestParam(required = false) String town,
			@Parameter(description = "en, si or ta") @RequestParam(required = false) String lang,
			@RequestParam(defaultValue = "false") boolean female,
			@Parameter(description = "featured, rating, pass or price") @RequestParam(defaultValue = "featured") String sort) {
		var filter = new Filter(parseClass(cls), blankToNull(town), parseLang(lang), female, parseSort(sort));
		return ResponseEntity.ok().cacheControl(SHORT).body(marketplace.search(filter));
	}

	@Operation(summary = "A school's public profile: school, branches, instructors and visible packages")
	@GetMapping("/public/schools/{slug}")
	ResponseEntity<SchoolProfile> school(@PathVariable String slug) {
		return marketplace.profile(slug).map(p -> ResponseEntity.ok().cacheControl(SHORT).body(p))
			.orElseThrow(() -> new NotFoundException("school", slug));
	}

	@Operation(summary = "Published reviews of a school, newest first")
	@GetMapping("/public/schools/{slug}/reviews")
	ResponseEntity<List<PublicReview>> reviews(@PathVariable String slug, @RequestParam(required = false) String cls) {
		return marketplace.reviewsOf(slug, parseClass(cls)).map(r -> ResponseEntity.ok().cacheControl(SHORT).body(r))
			.orElseThrow(() -> new NotFoundException("school", slug));
	}

	@Operation(summary = "Latest reviews across all listed schools (home page)")
	@GetMapping("/public/reviews/featured")
	ResponseEntity<List<PublicReview>> featured(@RequestParam(defaultValue = "6") @Min(1) @Max(24) int limit) {
		return ResponseEntity.ok().cacheControl(SHORT).body(marketplace.featuredReviews(limit));
	}

	@Operation(summary = "Home page figures: listed schools, average pass rate, prices per class")
	@GetMapping("/public/stats")
	ResponseEntity<PublicStats> stats() {
		return ResponseEntity.ok().cacheControl(SHORT).body(marketplace.stats());
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	private static VehicleClass parseClass(String cls) {
		String v = blankToNull(cls);
		if (v == null) {
			return null;
		}
		try {
			return VehicleClass.valueOf(v.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new InvalidParameterException("cls", "cls must be A, B, B1 or C.");
		}
	}

	private static String parseLang(String lang) {
		String v = blankToNull(lang);
		if (v == null) {
			return null;
		}
		v = v.toLowerCase(Locale.ROOT);
		if (!List.of("en", "si", "ta").contains(v)) {
			throw new InvalidParameterException("lang", "lang must be en, si or ta.");
		}
		return v;
	}

	private static Sort parseSort(String sort) {
		try {
			return Sort.valueOf(sort.strip().toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new InvalidParameterException("sort", "sort must be featured, rating, pass or price.");
		}
	}
}
