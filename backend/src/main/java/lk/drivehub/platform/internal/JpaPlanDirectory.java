package lk.drivehub.platform.internal;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import lk.drivehub.platform.PlanDirectory;
import lk.drivehub.platform.PlanView;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaPlanDirectory implements PlanDirectory {

	private final PlanRepository plans;

	JpaPlanDirectory(PlanRepository plans) {
		this.plans = plans;
	}

	@Override
	public Map<UUID, String> codesById() {
		return plans.findAll().stream().collect(Collectors.toUnmodifiableMap(Plan::getId, Plan::code));
	}

	@Override
	public Optional<PlanView> byId(UUID planId) {
		return planId == null ? Optional.empty() : plans.findById(planId).map(Plan::toView);
	}

	@Override
	public List<PlanView> all() {
		return plans.findAll().stream().sorted(Comparator.comparing(Plan::price)).map(Plan::toView).toList();
	}
}
