package lk.drivehub.devdata;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lk.drivehub.shared.domain.PhoneNumbers;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Local only ({@code drivehub.auth.demo-accounts=true}): the demo sign-in accounts, so the login
 * page can offer one-tap sign-in like the browser demo's role picker. Never enable elsewhere.
 */
@Tag(name = "Auth")
@RestController
@ConditionalOnProperty(name = "drivehub.auth.demo-accounts", havingValue = "true")
class DemoAccountsController {

	private final DemoAccounts accounts;

	DemoAccountsController(DemoAccounts accounts) {
		this.accounts = accounts;
	}

	@Operation(summary = "Local demo accounts (phones use the fixed code 246810)")
	@GetMapping("/auth/demo-accounts")
	List<DemoAccounts.Account> list() {
		return accounts.list().stream()
			.map(a -> new DemoAccounts.Account(a.role(), a.name(), a.phone() == null ? null : PhoneNumbers.display(a.phone()), a.email(),
					a.password()))
			.toList();
	}
}
