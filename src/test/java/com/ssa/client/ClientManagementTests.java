package com.ssa.client;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClientManagementTests {

	private static final String PASSWORD = "correct-horse-1";

	private static final String NEW_STAFF = "{\"username\":\"staff\",\"role\":\"STAFF\",\"password\":\""
			+ PASSWORD + "\"}";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	MockHttpSession admin;

	@BeforeEach
	void startEmptyWithOneAdmin() throws Exception {
		for (String table : new String[] { "commission", "student", "agent", "app_user" }) {
			jdbc.update("delete from " + table);
		}
		admin = session(setup().andExpect(status().isOk()));
	}

	@Test
	void usernamesMustBeValidAndUnique() throws Exception {
		call(admin, HttpMethod.POST, "/api/users", NEW_STAFF.replace(PASSWORD, "four")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());
		call(admin, HttpMethod.POST, "/api/users", NEW_STAFF.replace("staff", "a b")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.username").exists());
		call(admin, HttpMethod.POST, "/api/users", NEW_STAFF).andExpect(status().isCreated());
		call(admin, HttpMethod.POST, "/api/users", NEW_STAFF.replace("staff", "Staff")).andExpect(status().isConflict());
	}

	@Test
	void setupWorksOnlyOnce() throws Exception {
		setup().andExpect(status().isConflict());
	}

	@Test
	void dataNeedsLoginAndWritesNeedCsrfToken() throws Exception {
		for (String path : new String[] { "students", "agents", "commissions", "users", "dashboard" }) {
			mvc.perform(request(HttpMethod.GET, "/api/" + path)).andExpect(status().isUnauthorized());
		}
		mvc.perform(request(HttpMethod.POST, "/api/agents").session(admin)
			.contentType(MediaType.APPLICATION_JSON)
			.content(agentJson("A", "10", true))).andExpect(status().isForbidden());
	}

	@Test
	void logoutEndsTheSession() throws Exception {
		call(admin, HttpMethod.GET, "/api/dashboard", null).andExpect(status().isOk());
		call(admin, HttpMethod.POST, "/api/auth/logout", null).andExpect(status().isNoContent());
		assertThat(admin.isInvalid()).isTrue();
	}

	@Test
	void accountLocksAfterFiveWrongPasswords() throws Exception {
		login("ADMIN", PASSWORD).andExpect(status().isOk());
		for (int i = 0; i < 5; i++) {
			login("admin", "wrong").andExpect(status().isUnauthorized());
		}
		login("admin", PASSWORD).andExpect(status().isUnauthorized());
	}

	@Test
	void staffCannotManageUsersOrCommissionsAndLoseAccessWhenDeactivated() throws Exception {
		long staffId = id(call(admin, HttpMethod.POST, "/api/users", NEW_STAFF).andExpect(status().isCreated()));
		MockHttpSession staff = session(login("staff", PASSWORD).andExpect(status().isOk()));
		long agent = createAgent("10");
		createStudent(agent, "1000", "ENROLLED");

		call(staff, HttpMethod.GET, "/api/students", null).andExpect(status().isOk());
		call(staff, HttpMethod.GET, "/api/users", null).andExpect(status().isForbidden());
		call(staff, HttpMethod.POST, "/api/commissions/" + commissionId() + "/approve", null)
			.andExpect(status().isForbidden());
		call(staff, HttpMethod.DELETE, "/api/agents/" + agent, null).andExpect(status().isForbidden());

		call(admin, HttpMethod.PUT, "/api/users/" + staffId, "{\"role\":\"STAFF\",\"active\":false}")
			.andExpect(status().isOk());
		call(staff, HttpMethod.GET, "/api/students", null).andExpect(status().isUnauthorized());
	}

	@Test
	void passwordResetSignsTheUserOut() throws Exception {
		long staffId = id(call(admin, HttpMethod.POST, "/api/users", NEW_STAFF));
		MockHttpSession staff = session(login("staff", PASSWORD));
		call(admin, HttpMethod.POST, "/api/users/" + staffId + "/password", "{\"password\":\"another-pass-2\"}")
			.andExpect(status().isNoContent());
		call(staff, HttpMethod.GET, "/api/students", null).andExpect(status().isUnauthorized());
		login("staff", "another-pass-2").andExpect(status().isOk());
	}

	@Test
	void commissionIsCreatedOnEnrolmentThenApprovedAndPaidInOrder() throws Exception {
		long agent = createAgent("12.5");
		long student = createStudent(agent, "999.99", "APPLIED");
		expectCommissions("", 0);

		updateStudent(student, agent, "999.99", "ENROLLED").andExpect(status().isOk());
		updateStudent(student, agent, "999.99", "COMPLETED").andExpect(status().isOk());
		expectCommissions("", 1).andExpect(jsonPath("$.items[0].amount").value(125.0))
			.andExpect(jsonPath("$.items[0].status").value("PENDING"));

		String url = "/api/commissions/" + commissionId();
		String payment = "{\"paidDate\":\"2025-01-31\",\"paymentReference\":\"UTR1\"}";
		call(admin, HttpMethod.POST, url + "/pay", payment).andExpect(status().isConflict());
		call(admin, HttpMethod.POST, url + "/approve", null).andExpect(status().isOk());
		call(admin, HttpMethod.PUT, url, "{\"rate\":50}").andExpect(status().isConflict());
		call(admin, HttpMethod.POST, url + "/pay", payment).andExpect(jsonPath("$.status").value("PAID"));
		call(admin, HttpMethod.POST, url + "/cancel", null).andExpect(status().isConflict());

		updateStudent(student, agent, "999.99", "WITHDRAWN").andExpect(status().isOk());
		expectCommissions("?status=PAID", 1);
		call(admin, HttpMethod.GET, "/api/dashboard", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.students.WITHDRAWN").value(1))
			.andExpect(jsonPath("$.commissions[0].amount").value(125.0));
	}

	@Test
	void withdrawingCancelsUnpaidCommissionAndReenrollingCreatesANewOne() throws Exception {
		long agent = createAgent("10");
		long student = createStudent(agent, "1000", "ENROLLED");
		updateStudent(student, agent, "2000", "ENROLLED").andExpect(status().isConflict());
		updateStudent(student, agent, "1000", "WITHDRAWN").andExpect(status().isOk());
		expectCommissions("?status=CANCELLED", 1);
		updateStudent(student, agent, "2000", "ENROLLED").andExpect(status().isOk());
		expectCommissions("?status=PENDING", 1).andExpect(jsonPath("$.items[0].amount").value(200.0));
	}

	@Test
	void cancelledCommissionIsOnlyReplacedByHand() throws Exception {
		long agent = createAgent("10");
		long student = createStudent(agent, "1000", "ENROLLED");
		call(admin, HttpMethod.POST, "/api/commissions/" + commissionId() + "/cancel", null).andExpect(status().isOk());
		updateStudent(student, agent, "1000", "ENROLLED").andExpect(status().isOk());
		expectCommissions("?status=PENDING", 0);
		String body = "{\"studentId\":" + student + ",\"rate\":7.5}";
		call(admin, HttpMethod.POST, "/api/commissions", body).andExpect(status().isCreated())
			.andExpect(jsonPath("$.amount").value(75.0));
		call(admin, HttpMethod.POST, "/api/commissions", body).andExpect(status().isConflict());
	}

	@Test
	void recordsInUseCannotBeDeletedAndInactiveAgentsCannotBeAssigned() throws Exception {
		long agent = createAgent("10");
		long student = createStudent(agent, "1000", "ENROLLED");
		call(admin, HttpMethod.DELETE, "/api/agents/" + agent, null).andExpect(status().isConflict());
		call(admin, HttpMethod.DELETE, "/api/students/" + student, null).andExpect(status().isConflict());
		call(admin, HttpMethod.PUT, "/api/agents/" + agent, agentJson("Agent", "10", false)).andExpect(status().isOk());
		call(admin, HttpMethod.POST, "/api/students", studentJson(agent, "1000", "APPLIED"))
			.andExpect(status().isBadRequest());
		updateStudent(student, agent, "1000", "COMPLETED").andExpect(status().isOk());
	}

	@Test
	void searchAndValidation() throws Exception {
		long agent = createAgent("10");
		createStudent(agent, "0", "ENQUIRY");
		call(admin, HttpMethod.GET, "/api/students?q=RAVI&status=ENQUIRY&agentId=" + agent, null)
			.andExpect(jsonPath("$.total").value(1));
		call(admin, HttpMethod.GET, "/api/students?q=nobody", null).andExpect(jsonPath("$.total").value(0));
		call(admin, HttpMethod.GET, "/api/agents?q=agent", null).andExpect(jsonPath("$.total").value(1));
		call(admin, HttpMethod.POST, "/api/agents", agentJson(" ", "101", true)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").exists())
			.andExpect(jsonPath("$.errors.commissionRate").exists());
	}

	private ResultActions call(MockHttpSession session, HttpMethod method, String url, String json) throws Exception {
		MockHttpServletRequestBuilder builder = request(method, url).with(csrf());
		if (session != null) {
			builder.session(session);
		}
		if (json != null) {
			builder.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return mvc.perform(builder);
	}

	private ResultActions setup() throws Exception {
		return call(null, HttpMethod.POST, "/api/auth/setup",
				"{\"username\":\"Admin\",\"password\":\"" + PASSWORD + "\"}");
	}

	private ResultActions login(String username, String password) throws Exception {
		return call(null, HttpMethod.POST, "/api/auth/login",
				"{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
	}

	private ResultActions expectCommissions(String query, int total) throws Exception {
		return call(admin, HttpMethod.GET, "/api/commissions" + query, null)
			.andExpect(jsonPath("$.total").value(total));
	}

	private static MockHttpSession session(ResultActions result) {
		return (MockHttpSession) result.andReturn().getRequest().getSession(false);
	}

	private static long id(ResultActions result) throws Exception {
		return JsonPath.<Number>read(result.andReturn().getResponse().getContentAsString(), "$.id").longValue();
	}

	private long createAgent(String rate) throws Exception {
		return id(call(admin, HttpMethod.POST, "/api/agents", agentJson("Agent", rate, true))
			.andExpect(status().isCreated()));
	}

	private long createStudent(long agent, String fee, String status) throws Exception {
		return id(call(admin, HttpMethod.POST, "/api/students", studentJson(agent, fee, status))
			.andExpect(status().isCreated()));
	}

	private ResultActions updateStudent(long id, long agent, String fee, String status) throws Exception {
		return call(admin, HttpMethod.PUT, "/api/students/" + id, studentJson(agent, fee, status));
	}

	private long commissionId() {
		return jdbc.queryForObject("select max(id) from commission", Long.class);
	}

	private static String agentJson(String name, String rate, boolean active) {
		return "{\"name\":\"" + name + "\",\"commissionRate\":" + rate + ",\"active\":" + active + "}";
	}

	private static String studentJson(long agent, String fee, String status) {
		return "{\"name\":\"Ravi Kumar\",\"fee\":" + fee + ",\"status\":\"" + status + "\",\"agentId\":" + agent + "}";
	}

}
