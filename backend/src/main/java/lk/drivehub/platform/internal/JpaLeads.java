package lk.drivehub.platform.internal;

import java.util.List;

import lk.drivehub.platform.LeadView;
import lk.drivehub.platform.Leads;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
class JpaLeads implements Leads {

	private final SalesLeadRepository leads;

	JpaLeads(SalesLeadRepository leads) {
		this.leads = leads;
	}

	@Override
	public List<LeadView> all() {
		return leads.findAllByOrderByCreatedAtDesc().stream().map(SalesLead::toView).toList();
	}
}
