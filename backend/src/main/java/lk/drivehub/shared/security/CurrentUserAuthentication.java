package lk.drivehub.shared.security;

import java.util.Collection;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Authentication whose principal is the {@link CurrentUser}; inject it with {@code @AuthenticationPrincipal}. */
class CurrentUserAuthentication extends AbstractAuthenticationToken {

	private final CurrentUser user;
	private final Jwt jwt;

	CurrentUserAuthentication(CurrentUser user, Jwt jwt, Collection<? extends GrantedAuthority> authorities) {
		super(authorities);
		this.user = user;
		this.jwt = jwt;
		setAuthenticated(true);
	}

	@Override
	public Object getCredentials() {
		return jwt;
	}

	@Override
	public CurrentUser getPrincipal() {
		return user;
	}
}
