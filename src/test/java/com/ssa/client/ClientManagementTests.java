package com.ssa.client;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import com.ssa.client.common.Dates;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClientManagementTests {

	static final String PASSWORD = "correct-horse-1";

	static final String STAFF_PASSWORD = "staff-password-2";

	static final String DAY = "2026-06-02";

	static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F' };

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	JsonMapper json;

	@Autowired
	PasswordEncoder encoder;

	MockHttpSession admin;

	/** The ids of the sample data. */
	record Data(long college, long otherCollege, long course, long agent, long cash, long bank, long student) {
	}

	@BeforeEach
	void startEmptyWithOneAdmin() throws Exception {
		// The change history cannot be emptied, and nothing in it refers to these rows
		for (String table : List.of("document", "payment", "student", "course", "college", "account", "agent",
				"app_user")) {
			jdbc.update("delete from " + table);
		}
		admin = session(post(null, "/api/auth/setup", map("username", "admin", "password", PASSWORD))
			.andExpect(status().isOk()));
	}

	// Sign-in and users

	@Test
	void setupWorksOnlyOnce() throws Exception {
		post(null, "/api/auth/setup", map("username", "other", "password", PASSWORD)).andExpect(status().isConflict());
	}

	@Test
	void dataNeedsLoginAndWritesNeedCsrfToken() throws Exception {
		for (String path : List.of("students", "agents", "colleges", "accounts", "payments", "users", "audit",
				"dashboard", "reports/colleges")) {
			mvc.perform(request(HttpMethod.GET, "/api/" + path)).andExpect(status().isUnauthorized());
		}
		mvc.perform(request(HttpMethod.POST, "/api/agents").session(admin)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"A\",\"active\":true}")).andExpect(status().isForbidden());
	}

	@Test
	void theSessionIdOnlyChangesAtSignIn() throws Exception {
		// A changing ID would sign out requests sent at the same time, as pages load several things at once
		String id = admin.getId();
		get(admin, "/api/dashboard").andExpect(status().isOk());
		get(admin, "/api/colleges").andExpect(status().isOk());
		assertThat(admin.getId()).isEqualTo(id);
		assertThat(admin.isInvalid()).isFalse();
	}

	@Test
	void logoutEndsTheSession() throws Exception {
		get(admin, "/api/dashboard").andExpect(status().isOk());
		post(admin, "/api/auth/logout", null).andExpect(status().isNoContent());
		assertThat(admin.isInvalid()).isTrue();
	}

	@Test
	void accountLocksAfterFiveWrongPasswords() throws Exception {
		login("ADMIN", PASSWORD).andExpect(status().isOk());
		for (int i = 0; i < 5; i++) {
			login("admin", "wrong-password").andExpect(status().isUnauthorized());
		}
		login("admin", PASSWORD).andExpect(status().isUnauthorized());
	}

	@Test
	void usernamesAndPasswordsAreChecked() throws Exception {
		Map<String, Object> staff = map("username", "staff", "password", PASSWORD, "role", "STAFF");
		post(admin, "/api/users", with(staff, "password", "short-pw1")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());
		post(admin, "/api/users", with(staff, "username", "a b")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.username").exists());
		post(admin, "/api/users", staff).andExpect(status().isCreated());
		post(admin, "/api/users", with(staff, "username", "Staff")).andExpect(status().isConflict());
	}

	@Test
	void newUsersChooseTheirOwnPasswordBeforeDoingAnythingElse() throws Exception {
		post(admin, "/api/users", map("username", "staff", "password", PASSWORD, "role", "STAFF"))
			.andExpect(status().isCreated());
		MockHttpSession staff = session(
				login("staff", PASSWORD).andExpect(jsonPath("$.mustChangePassword").value(true)));
		get(staff, "/api/students").andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
		get(staff, "/api/auth/status").andExpect(jsonPath("$.user.mustChangePassword").value(true));
		post(staff, "/api/auth/password", map("currentPassword", PASSWORD, "newPassword", PASSWORD))
			.andExpect(status().isBadRequest());

		staff = session(post(staff, "/api/auth/password",
				map("currentPassword", PASSWORD, "newPassword", STAFF_PASSWORD)).andExpect(status().isNoContent()));
		get(staff, "/api/students").andExpect(status().isOk());
		get(staff, "/api/auth/status").andExpect(jsonPath("$.user.mustChangePassword").value(false));
	}

	@Test
	void anOldShortPasswordMustBeReplacedAtSignIn() throws Exception {
		jdbc.update("update app_user set password_hash = ? where username = 'admin'", encoder.encode("admin"));
		MockHttpSession session = session(login("admin", "admin").andExpect(status().isOk())
			.andExpect(jsonPath("$.mustChangePassword").value(true)));
		get(session, "/api/dashboard").andExpect(status().isForbidden());
	}

	@Test
	void staffHaveLimitedRightsAndLoseAccessWhenDeactivated() throws Exception {
		MockHttpSession staff = staff();
		long staffId = jdbc.queryForObject("select id from app_user where username = 'staff'", Long.class);
		get(staff, "/api/users").andExpect(status().isForbidden());
		get(staff, "/api/audit").andExpect(status().isForbidden());
		get(staff, "/api/accounts").andExpect(status().isOk());
		post(staff, "/api/accounts", map("name", "Petty cash", "type", "CASH", "openingBalance", 0, "active", true))
			.andExpect(status().isForbidden());
		post(staff, "/api/colleges", map("name", "Staff College", "active", true)).andExpect(status().isCreated());

		put(admin, "/api/users/" + staffId, map("role", "STAFF", "active", false)).andExpect(status().isOk());
		get(staff, "/api/students").andExpect(status().isUnauthorized());
	}

	@Test
	void passwordResetSignsTheUserOutAndAsksForANewPassword() throws Exception {
		MockHttpSession staff = staff();
		long staffId = jdbc.queryForObject("select id from app_user where username = 'staff'", Long.class);
		post(admin, "/api/users/" + staffId + "/password", map("password", "temporary-pass-3"))
			.andExpect(status().isNoContent());
		get(staff, "/api/students").andExpect(status().isUnauthorized());
		login("staff", "temporary-pass-3").andExpect(jsonPath("$.mustChangePassword").value(true));
	}

	// Money

	@Test
	void everyTotalFollowsFromTheLedger() throws Exception {
		Data d = sampleData();
		long cashFee = id(pay("FEE_COLLECTED", "CASH", null, d.cash(), "30000", "studentId", d.student()));
		pay("FEE_COLLECTED", "UPI", null, d.bank(), "20000.50", "studentId", d.student());
		// The student's college and agent are filled in
		pay("PAID_TO_COLLEGE", "BANK", d.bank(), null, "40000", "studentId", d.student())
			.andExpect(jsonPath("$.collegeId").value(d.college()));
		pay("AGENT_COMMISSION", "CASH", d.cash(), null, "5000", "studentId", d.student())
			.andExpect(jsonPath("$.agentId").value(d.agent()));
		pay("SERVICE_CHARGE", "BANK", null, d.bank(), "2500", "collegeId", d.college());
		pay("ADVANCE_TO_COLLEGE", "BANK", d.bank(), null, "10000", "collegeId", d.college());
		pay("TRANSFER", "CASH", d.cash(), d.bank(), "10000");

		get(admin, "/api/students/" + d.student()).andExpect(status().isOk())
			.andExpect(jsonPath("$.summary.collected").value(50000.50))
			.andExpect(jsonPath("$.summary.balanceDue").value(49999.50))
			.andExpect(jsonPath("$.summary.paidToCollege").value(40000))
			.andExpect(jsonPath("$.summary.agentCommission").value(5000))
			.andExpect(jsonPath("$.summary.net").value(5000.50))
			.andExpect(jsonPath("$.payments.length()").value(4));
		get(admin, "/api/students?q=priya").andExpect(jsonPath("$.items[0].balance").value(49999.50))
			.andExpect(jsonPath("$.items[0].paidToCollege").value(40000));

		// 20,000 + 30,000 - 5,000 - 10,000 and 50,000 + 20,000.50 - 40,000 + 2,500 - 10,000 + 10,000
		get(admin, "/api/dashboard").andExpect(jsonPath("$.cashInHand").value(35000))
			.andExpect(jsonPath("$.inBank").value(32500.50))
			.andExpect(jsonPath("$.admissionsTotal").value(1))
			.andExpect(jsonPath("$.overall.feesCollected").value(50000.50))
			.andExpect(jsonPath("$.overall.serviceCharge").value(2500))
			.andExpect(jsonPath("$.overall.paidToColleges").value(50000))
			.andExpect(jsonPath("$.overall.agentCommission").value(5000))
			.andExpect(jsonPath("$.overall.net").value(-2499.50));

		get(admin, "/api/reports/colleges").andExpect(jsonPath("$[0].id").value(d.college()))
			.andExpect(jsonPath("$[0].admissions").value(1))
			.andExpect(jsonPath("$[0].feesCollected").value(50000.50))
			.andExpect(jsonPath("$[0].paidToCollege").value(40000))
			.andExpect(jsonPath("$[0].advances").value(10000))
			.andExpect(jsonPath("$[0].serviceCharge").value(2500));
		get(admin, "/api/reports/colleges?from=2026-07-01").andExpect(jsonPath("$[0].feesCollected").value(0));
		get(admin, "/api/reports/agents").andExpect(jsonPath("$[0].admissions").value(1))
			.andExpect(jsonPath("$[0].feesCollected").value(50000.50))
			.andExpect(jsonPath("$[0].commissionPaid").value(5000));

		get(admin, "/api/payments?studentId=" + d.student()).andExpect(jsonPath("$.total").value(4))
			.andExpect(jsonPath("$.moneyIn").value(50000.50))
			.andExpect(jsonPath("$.moneyOut").value(45000));
		get(admin, "/api/payments?accountId=" + d.cash()).andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.moneyIn").value(30000))
			.andExpect(jsonPath("$.moneyOut").value(15000));

		// A cancelled entry stays in the list but no longer counts
		MockHttpSession staff = staff();
		String cancel = "/api/payments/" + cashFee + "/cancel";
		post(staff, cancel, map("reason", "Entered twice")).andExpect(status().isForbidden());
		post(admin, cancel, map("reason", "")).andExpect(status().isBadRequest());
		post(admin, cancel, map("reason", "Entered twice")).andExpect(status().isOk())
			.andExpect(jsonPath("$.cancelReason").value("Entered twice"))
			.andExpect(jsonPath("$.cancelledBy").value("admin"));
		post(admin, cancel, map("reason", "Again")).andExpect(status().isConflict());

		get(admin, "/api/students/" + d.student()).andExpect(jsonPath("$.summary.collected").value(20000.50))
			.andExpect(jsonPath("$.payments.length()").value(4));
		get(admin, "/api/dashboard").andExpect(jsonPath("$.cashInHand").value(5000));
		get(admin, "/api/payments?accountId=" + d.cash()).andExpect(jsonPath("$.total").value(2));
		get(admin, "/api/payments?cancelled=true&accountId=" + d.cash()).andExpect(jsonPath("$.total").value(3));
		get(admin, "/api/audit?entityType=PAYMENT&entityId=" + cashFee)
			.andExpect(jsonPath("$.items[0].action").value("CANCEL"))
			.andExpect(jsonPath("$.items[0].username").value("admin"))
			.andExpect(jsonPath("$.items[1].action").value("CREATE"));
	}

	@Test
	void paymentsThatDoNotAddUpAreRefused() throws Exception {
		Data d = sampleData();
		long otherAgent = id(post(admin, "/api/agents", map("name", "Other Agent", "active", true)));
		pay("FEE_COLLECTED", "CASH", null, d.cash(), "100").andExpect(status().isBadRequest());
		pay("FEE_COLLECTED", "CASH", null, d.bank(), "100", "studentId", d.student())
			.andExpect(status().isBadRequest());
		pay("FEE_COLLECTED", "UPI", null, d.cash(), "100", "studentId", d.student())
			.andExpect(status().isBadRequest());
		pay("FEE_COLLECTED", "CASH", d.cash(), d.cash(), "100", "studentId", d.student())
			.andExpect(status().isBadRequest());
		pay("TRANSFER", "CASH", d.cash(), d.cash(), "100").andExpect(status().isBadRequest());
		pay("PAID_TO_COLLEGE", "BANK", d.bank(), null, "100", "studentId", d.student(), "collegeId",
				d.otherCollege())
			.andExpect(status().isBadRequest());
		pay("AGENT_COMMISSION", "BANK", d.bank(), null, "100", "studentId", d.student(), "agentId", otherAgent)
			.andExpect(status().isBadRequest());
		pay("ADVANCE_TO_COLLEGE", "BANK", d.bank(), null, "100", "collegeId", d.college(), "studentId",
				d.student())
			.andExpect(status().isBadRequest());
		pay("PAID_TO_COLLEGE", "BANK", d.bank(), null, "0", "collegeId", d.college())
			.andExpect(status().isBadRequest());
		pay("PAID_TO_COLLEGE", "BANK", d.bank(), null, "1.234", "collegeId", d.college())
			.andExpect(status().isBadRequest());
		post(admin, "/api/payments",
				with(payment("SERVICE_CHARGE", "BANK", null, d.bank(), "100"), "paymentDate",
						Dates.today().plusDays(2).toString()))
			.andExpect(status().isBadRequest());

		put(admin, "/api/accounts/" + d.cash(),
				map("name", "Office cash", "type", "CASH", "openingBalance", 20000, "active", false))
			.andExpect(status().isOk());
		pay("FEE_COLLECTED", "CASH", null, d.cash(), "100", "studentId", d.student())
			.andExpect(status().isBadRequest());
		assertThat(jdbc.queryForObject("select count(*) from payment", Long.class)).isZero();
	}

	// Admissions

	@Test
	void admissionsKeepCollegeCourseAndPaymentsConsistent() throws Exception {
		Data d = sampleData();
		post(admin, "/api/students", student(d.otherCollege(), d.course(), null)).andExpect(status().isBadRequest());
		post(admin, "/api/students", with(student(d.college(), null, null), "admissionDate",
				Dates.today().plusDays(1).toString()))
			.andExpect(status().isBadRequest());

		get(admin, "/api/students?q=PRIYA").andExpect(jsonPath("$.total").value(1));
		get(admin, "/api/students?q=APP-1").andExpect(jsonPath("$.total").value(1));
		get(admin, "/api/students?collegeId=" + d.otherCollege()).andExpect(jsonPath("$.total").value(0));
		get(admin, "/api/students?agentId=" + d.agent() + "&from=2026-06-01&to=2026-06-30")
			.andExpect(jsonPath("$.total").value(1));

		// The college can change until money has been paid to it for this student
		put(admin, "/api/students/" + d.student(), student(d.otherCollege(), null, d.agent()))
			.andExpect(status().isOk());
		put(admin, "/api/students/" + d.student(), student(d.college(), d.course(), d.agent()))
			.andExpect(status().isOk());
		pay("PAID_TO_COLLEGE", "BANK", d.bank(), null, "1000", "studentId", d.student());
		put(admin, "/api/students/" + d.student(), student(d.otherCollege(), null, d.agent()))
			.andExpect(status().isConflict());
		delete(admin, "/api/students/" + d.student()).andExpect(status().isConflict());

		long mistake = id(post(admin, "/api/students", student(d.college(), null, null)));
		MockHttpSession staff = staff();
		delete(staff, "/api/students/" + mistake).andExpect(status().isForbidden());
		delete(admin, "/api/students/" + mistake).andExpect(status().isNoContent());
		get(admin, "/api/audit?entityType=STUDENT&entityId=" + mistake)
			.andExpect(jsonPath("$.items[0].action").value("DELETE"))
			.andExpect(jsonPath("$.items[0].beforeData").isNotEmpty());
	}

	@Test
	void collegeCourseAndAccountNamesAreUnique() throws Exception {
		Data d = sampleData();
		post(admin, "/api/colleges", map("name", "green valley college", "active", true))
			.andExpect(status().isConflict());
		post(admin, "/api/colleges/" + d.college() + "/courses", map("name", "B.SC NURSING", "active", true))
			.andExpect(status().isConflict());
		post(admin, "/api/colleges/" + d.otherCollege() + "/courses", map("name", "B.Sc Nursing", "active", true))
			.andExpect(status().isCreated());
		post(admin, "/api/accounts", map("name", "office cash", "type", "CASH", "openingBalance", 0, "active", true))
			.andExpect(status().isConflict());
		get(admin, "/api/colleges").andExpect(jsonPath("$[0].courses[0].name").value("B.Sc Nursing"));
	}

	// Documents

	@Test
	void documentsAreCheckedStoredAndServedSafely() throws Exception {
		Data d = sampleData();
		String url = "/api/students/" + d.student() + "/documents";
		upload(url, "../../aadhaar.jpg", JPEG, "AADHAAR").andExpect(status().isCreated())
			.andExpect(jsonPath("$.contentType").value("image/jpeg"))
			.andExpect(jsonPath("$.originalName").value("aadhaar.jpg"));
		upload(url, "fake.jpg", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8), "PHOTO")
			.andExpect(status().isBadRequest());
		upload(url, "empty.jpg", new byte[0], "PHOTO").andExpect(status().isBadRequest());

		long doc = ((Number) JsonPath.read(body(get(admin, "/api/students/" + d.student())), "$.documents[0].id"))
			.longValue();
		get(admin, "/api/documents/" + doc + "/file").andExpect(status().isOk())
			.andExpect(content().bytes(JPEG))
			.andExpect(content().contentType("image/jpeg"))
			.andExpect(header().string("X-Content-Type-Options", "nosniff"))
			.andExpect(header().string("Content-Security-Policy", "sandbox"));
		mvc.perform(request(HttpMethod.GET, "/api/documents/" + doc + "/file")).andExpect(status().isUnauthorized());
		delete(admin, "/api/students/" + d.student()).andExpect(status().isConflict());

		MockHttpSession staff = staff();
		delete(staff, "/api/documents/" + doc).andExpect(status().isForbidden());
		delete(admin, "/api/documents/" + doc).andExpect(status().isNoContent());
		get(admin, "/api/documents/" + doc + "/file").andExpect(status().isNotFound());

		long payment = id(pay("FEE_COLLECTED", "CASH", null, d.cash(), "500", "studentId", d.student()));
		upload("/api/payments/" + payment + "/documents", "receipt.pdf",
				"%PDF-1.4 test".getBytes(StandardCharsets.UTF_8), null)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.docType").value("RECEIPT"));
		get(admin, "/api/payments/" + payment).andExpect(jsonPath("$.documents.length()").value(1))
			.andExpect(jsonPath("$.payment.documents").value(1));
	}

	// History

	@Test
	void theChangeHistoryCannotBeChangedOrDeleted() throws Exception {
		assertThat(jdbc.queryForObject("select count(*) from audit_log", Long.class)).isPositive();
		assertThatThrownBy(() -> jdbc.update("update audit_log set summary = 'changed'")).hasMessageContaining(
				"cannot be changed");
		assertThatThrownBy(() -> jdbc.update("delete from audit_log")).hasMessageContaining("cannot be changed");
		assertThatThrownBy(() -> jdbc.update("truncate audit_log")).hasMessageContaining("cannot be changed");
		login("admin", "wrong-password");
		get(admin, "/api/audit?q=wrong password").andExpect(jsonPath("$.items[0].action").value("LOGIN_FAILED"));
	}

	// Helpers

	Data sampleData() throws Exception {
		long college = id(post(admin, "/api/colleges", map("name", "Green Valley College", "city", "Chennai", "active",
				true)).andExpect(status().isCreated()));
		long other = id(post(admin, "/api/colleges", map("name", "Hill Top College", "active", true)));
		long course = id(post(admin, "/api/colleges/" + college + "/courses",
				map("name", "B.Sc Nursing", "active", true)).andExpect(status().isCreated()));
		long agent = id(post(admin, "/api/agents", map("name", "Ravi Agent", "phone", "9000000001", "active", true))
			.andExpect(status().isCreated()));
		long cash = id(post(admin, "/api/accounts",
				map("name", "Office cash", "type", "CASH", "openingBalance", 20000, "active", true))
			.andExpect(status().isCreated()));
		long bank = id(post(admin, "/api/accounts", map("name", "Main bank", "type", "BANK", "bankName", "Indian Bank",
				"lastDigits", "1234", "openingBalance", 50000, "active", true)).andExpect(status().isCreated()));
		long student = id(post(admin, "/api/students", student(college, course, agent)).andExpect(status().isCreated()));
		return new Data(college, other, course, agent, cash, bank, student);
	}

	static Map<String, Object> student(long college, Long course, Long agent) {
		return map("admissionDate", "2026-06-01", "name", "Priya Kumar", "fatherName", "Kumar S", "phone",
				"98765 43210", "address", "Chennai", "collegeId", college, "courseId", course, "applicationNo", "APP-1",
				"agentId", agent, "totalFee", new BigDecimal("100000"));
	}

	static Map<String, Object> payment(String type, String mode, Long from, Long to, String amount) {
		return map("paymentDate", DAY, "amount", new BigDecimal(amount), "type", type, "mode", mode, "fromAccountId",
				from, "toAccountId", to);
	}

	ResultActions pay(String type, String mode, Long from, Long to, String amount, Object... links)
			throws Exception {
		Map<String, Object> body = payment(type, mode, from, to, amount);
		body.putAll(map(links));
		return post(admin, "/api/payments", body);
	}

	/** Adds a staff user who has already chosen their own password. */
	MockHttpSession staff() throws Exception {
		post(admin, "/api/users", map("username", "staff", "password", PASSWORD, "role", "STAFF"))
			.andExpect(status().isCreated());
		MockHttpSession first = session(login("staff", PASSWORD).andExpect(status().isOk()));
		return session(post(first, "/api/auth/password",
				map("currentPassword", PASSWORD, "newPassword", STAFF_PASSWORD)).andExpect(status().isNoContent()));
	}

	ResultActions upload(String url, String name, byte[] bytes, String docType) throws Exception {
		var request = multipart(url).file(new MockMultipartFile("file", name, "image/jpeg", bytes))
			.session(admin)
			.with(csrf());
		if (docType != null) {
			request.param("docType", docType);
		}
		return mvc.perform(request);
	}

	ResultActions login(String username, String password) throws Exception {
		return post(null, "/api/auth/login", map("username", username, "password", password));
	}

	ResultActions get(MockHttpSession session, String url) throws Exception {
		return call(session, HttpMethod.GET, url, null);
	}

	ResultActions post(MockHttpSession session, String url, Object body) throws Exception {
		return call(session, HttpMethod.POST, url, body);
	}

	ResultActions put(MockHttpSession session, String url, Object body) throws Exception {
		return call(session, HttpMethod.PUT, url, body);
	}

	ResultActions delete(MockHttpSession session, String url) throws Exception {
		return call(session, HttpMethod.DELETE, url, null);
	}

	ResultActions call(MockHttpSession session, HttpMethod method, String url, Object body) throws Exception {
		MockHttpServletRequestBuilder request = request(method, url).with(csrf());
		if (session != null) {
			request.session(session);
		}
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
		}
		return mvc.perform(request);
	}

	static MockHttpSession session(ResultActions result) {
		return (MockHttpSession) result.andReturn().getRequest().getSession(false);
	}

	static String body(ResultActions result) throws Exception {
		return result.andReturn().getResponse().getContentAsString();
	}

	static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(body(result), "$.id")).longValue();
	}

	/** Allows null values, unlike Map.of. */
	static Map<String, Object> map(Object... keysAndValues) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			map.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return map;
	}

	static Map<String, Object> with(Map<String, Object> map, String key, Object value) {
		Map<String, Object> copy = new LinkedHashMap<>(map);
		copy.put(key, value);
		return copy;
	}

}
