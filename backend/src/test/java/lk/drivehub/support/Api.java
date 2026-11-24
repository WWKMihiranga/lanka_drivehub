package lk.drivehub.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

import lk.drivehub.devdata.DemoIds;

import org.springframework.boot.test.context.TestComponent;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Signs in like the frontend does: SMS code (fixed 246810 in tests) or admin password. */
@TestComponent
public class Api {

	public static final String CODE = "246810";
	public static final String OWNER = "077 100 0001";
	public static final String INSTRUCTOR = "077 100 0002";
	public static final String FRONT_DESK = "077 100 0003";

	private final MockMvc mvc;

	public Api(MockMvc mvc) {
		this.mvc = mvc;
	}

	public record Session(String token, Cookie refresh, String body) {

		public MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b) {
			return b.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		}
	}

	private final java.util.Map<String, Session> sessions = new java.util.concurrent.ConcurrentHashMap<>();

	/** Cached per phone (the OTP rate limit is 3 per 10 minutes, as in production). */
	public Session signIn(String phone) throws Exception {
		Session s = sessions.get(phone);
		if (s == null) {
			s = signInFresh(phone);
			sessions.put(phone, s);
		}
		return s;
	}

	/** Always a new OTP round trip (and a new refresh-token family). */
	public Session signInFresh(String phone) throws Exception {
		mvc.perform(post("/api/v1/auth/otp/request").contentType(MediaType.APPLICATION_JSON).content(json("phone", phone)))
			.andExpect(status().isAccepted());
		MvcResult r = mvc.perform(post("/api/v1/auth/otp/verify").contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\":\"" + phone + "\",\"code\":\"" + CODE + "\"}"))
			.andExpect(status().isOk())
			.andReturn();
		return session(r);
	}

	public Session admin() throws Exception {
		MvcResult r = mvc.perform(post("/api/v1/auth/password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"admin@drivehub.lk\",\"password\":\"drivehub-admin\"}"))
			.andExpect(status().isOk())
			.andReturn();
		return session(r);
	}

	public static Session session(MvcResult r) throws Exception {
		String body = r.getResponse().getContentAsString();
		return new Session(JsonPath.read(body, "$.accessToken"), r.getResponse().getCookie("dh_refresh"), body);
	}

	public static UUID id(String demoId) {
		return DemoIds.of(demoId);
	}

	public static String json(String k, String v) {
		return "{\"" + k + "\":\"" + v + "\"}";
	}

	public static <T> T read(MvcResult r, String path) throws Exception {
		return JsonPath.read(r.getResponse().getContentAsString(), path);
	}
}
