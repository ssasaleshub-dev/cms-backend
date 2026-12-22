package com.ssa.client.student;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Dates;
import com.ssa.client.common.PageResponse;
import com.ssa.client.common.SqlWhere;
import com.ssa.client.common.Text;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admissions. Students are the business's clients. */
@Service
@Transactional
public class StudentService {

	public record StudentRequest(@NotNull LocalDate admissionDate, @NotBlank @Size(max = 120) String name,
			@Size(max = 120) String fatherName,
			@Size(max = 20) @Pattern(regexp = "[0-9+() -]*", message = "Use only numbers, spaces and +") String phone,
			@Size(max = 500) String address, @NotNull Long collegeId, Long courseId,
			@Size(max = 60) String applicationNo, Long agentId,
			@DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal totalFee,
			@Size(max = 2000) String notes) {
	}

	/** One line of the student list, with what has been collected so far. */
	public record StudentRow(Long id, LocalDate admissionDate, String name, String fatherName, String phone,
			String applicationNo, Long collegeId, String collegeName, Long courseId, String courseName, Long agentId,
			String agentName, BigDecimal totalFee, BigDecimal collected, BigDecimal paidToCollege,
			BigDecimal balance) {
	}

	/** The stored record, as kept in the change history. */
	public record StudentData(Long id, LocalDate admissionDate, String name, String fatherName, String phone,
			String address, Long collegeId, Long courseId, String applicationNo, Long agentId, BigDecimal totalFee,
			String notes, String createdBy, OffsetDateTime createdAt) {
	}

	/** Net is what the business keeps: fees and service charges in, minus college and agent payments out. */
	public record Summary(BigDecimal totalFee, BigDecimal collected, BigDecimal balanceDue, BigDecimal serviceCharge,
			BigDecimal paidToCollege, BigDecimal agentCommission, BigDecimal net) {
	}

	record Ref(String name, boolean active) {
	}

	record CourseRef(Long collegeId, String name, boolean active) {
	}

	private static final String ROW = """
			select s.id, s.admission_date, s.name, s.father_name, s.phone, s.application_no, s.college_id,
			c.name as college_name, s.course_id, co.name as course_name, s.agent_id, a.name as agent_name,
			s.total_fee, t.collected, t.paid_to_college, s.total_fee - t.collected as balance
			from student s
			join college c on c.id = s.college_id
			left join course co on co.id = s.course_id
			left join agent a on a.id = s.agent_id
			cross join lateral (
			select coalesce(sum(p.amount) filter (where p.type = 'FEE_COLLECTED'), 0) as collected,
			coalesce(sum(p.amount) filter (where p.type = 'PAID_TO_COLLEGE'), 0) as paid_to_college
			from payment p where p.student_id = s.id and p.cancelled_at is null) t
			""";

	private static final String DATA = """
			select s.id, s.admission_date, s.name, s.father_name, s.phone, s.address, s.college_id, s.course_id,
			s.application_no, s.agent_id, s.total_fee, s.notes, u.username as created_by, s.created_at
			from student s left join app_user u on u.id = s.created_by where s.id = :id
			""";

	private final JdbcClient jdbc;

	private final AuditService audit;

	StudentService(JdbcClient jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public PageResponse<StudentRow> search(String q, Long collegeId, Long courseId, Long agentId, LocalDate from,
			LocalDate to, int page, int size) {
		int p = PageResponse.page(page);
		int s = PageResponse.size(size);
		SqlWhere where = new SqlWhere()
			.and("position(:q in lower(s.name || ' ' || coalesce(s.father_name, '') || ' ' || coalesce(s.phone, '')"
					+ " || ' ' || coalesce(s.application_no, ''))) > 0", "q", Text.lower(q))
			.and("s.college_id = :collegeId", "collegeId", collegeId)
			.and("s.course_id = :courseId", "courseId", courseId)
			.and("s.agent_id = :agentId", "agentId", agentId)
			.and("s.admission_date >= :from", "from", from)
			.and("s.admission_date <= :to", "to", to);
		long total = jdbc.sql("select count(*) from student s" + where.sql())
			.params(where.params())
			.query(Long.class)
			.single();
		List<StudentRow> items = jdbc
			.sql(ROW + where.sql() + " order by s.admission_date desc, s.id desc limit :limit offset :offset")
			.params(where.pageParams(p, s))
			.query(StudentRow.class)
			.list();
		return PageResponse.of(items, total, p, s);
	}

	@Transactional(readOnly = true)
	public StudentRow row(Long id) {
		return jdbc.sql(ROW + " where s.id = :id")
			.param("id", id)
			.query(StudentRow.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Student"));
	}

	@Transactional(readOnly = true)
	public StudentData data(Long id) {
		return jdbc.sql(DATA)
			.param("id", id)
			.query(StudentData.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Student"));
	}

	@Transactional(readOnly = true)
	public Summary summary(Long id, BigDecimal totalFee) {
		return jdbc.sql("""
				select coalesce(sum(amount) filter (where type = 'FEE_COLLECTED'), 0),
				coalesce(sum(amount) filter (where type = 'SERVICE_CHARGE'), 0),
				coalesce(sum(amount) filter (where type = 'PAID_TO_COLLEGE'), 0),
				coalesce(sum(amount) filter (where type = 'AGENT_COMMISSION'), 0)
				from payment where student_id = :id and cancelled_at is null
				""").param("id", id).query((rs, n) -> {
			BigDecimal collected = rs.getBigDecimal(1);
			BigDecimal service = rs.getBigDecimal(2);
			BigDecimal paid = rs.getBigDecimal(3);
			BigDecimal commission = rs.getBigDecimal(4);
			return new Summary(totalFee, collected, totalFee == null ? null : totalFee.subtract(collected), service,
					paid, commission, collected.add(service).subtract(paid).subtract(commission));
		}).single();
	}

	public StudentRow create(StudentRequest r) {
		Dates.notInFuture(r.admissionDate(), "Admission date");
		checkLinks(r, null);
		Long id = jdbc.sql("""
				insert into student (admission_date, name, father_name, phone, address, college_id, course_id,
				application_no, agent_id, total_fee, notes, created_by)
				values (:admissionDate, :name, :fatherName, :phone, :address, :collegeId, :courseId,
				:applicationNo, :agentId, :totalFee, :notes, :createdBy) returning id
				""").params(params(r)).param("createdBy", AuditService.currentUserId()).query(Long.class).single();
		StudentData after = data(id);
		audit.record("CREATE", "STUDENT", id, "Added admission of " + after.name(), null, after);
		return row(id);
	}

	public StudentRow update(Long id, StudentRequest r) {
		lock(id);
		StudentData before = data(id);
		if (!r.admissionDate().equals(before.admissionDate())) {
			Dates.notInFuture(r.admissionDate(), "Admission date");
		}
		checkLinks(r, before);
		// Payments to a college or agent were checked against this student's college and agent
		if (!Objects.equals(before.collegeId(), r.collegeId()) && exists(
				"select 1 from payment where student_id = :id and college_id is not null and cancelled_at is null", id)) {
			throw ApiException.conflict(
					"This student has payments linked to the college. Cancel them before changing the college.");
		}
		if (!Objects.equals(before.agentId(), r.agentId()) && exists(
				"select 1 from payment where student_id = :id and type = 'AGENT_COMMISSION' and cancelled_at is null",
				id)) {
			throw ApiException
				.conflict("This student has agent commission payments. Cancel them before changing the agent.");
		}
		Map<String, Object> params = params(r);
		params.put("id", id);
		jdbc.sql("""
				update student set admission_date = :admissionDate, name = :name, father_name = :fatherName,
				phone = :phone, address = :address, college_id = :collegeId, course_id = :courseId,
				application_no = :applicationNo, agent_id = :agentId, total_fee = :totalFee, notes = :notes
				where id = :id
				""").params(params).update();
		StudentData after = data(id);
		audit.record("UPDATE", "STUDENT", id, "Edited admission of " + after.name(), before, after);
		return row(id);
	}

	/** Only for a mistaken entry. A student with payments, even cancelled ones, is kept. */
	public void delete(Long id) {
		lock(id);
		StudentData before = data(id);
		if (exists("select 1 from payment where student_id = :id", id)) {
			throw ApiException.conflict("This student has payments, so the record must be kept");
		}
		if (exists("select 1 from document where student_id = :id", id)) {
			throw ApiException.conflict("Delete this student's documents first");
		}
		jdbc.sql("delete from student where id = :id").param("id", id).update();
		audit.record("DELETE", "STUDENT", id, "Deleted admission of " + before.name(), before, null);
	}

	private void checkLinks(StudentRequest r, StudentData before) {
		boolean isNew = before == null;
		Ref college = jdbc.sql("select name, active from college where id = :id")
			.param("id", r.collegeId())
			.query(Ref.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("College"));
		if ((isNew || !r.collegeId().equals(before.collegeId())) && !college.active()) {
			throw ApiException.badRequest(college.name() + " is marked inactive");
		}
		if (r.courseId() != null) {
			CourseRef course = jdbc.sql("select college_id, name, active from course where id = :id")
				.param("id", r.courseId())
				.query(CourseRef.class)
				.optional()
				.orElseThrow(() -> ApiException.notFound("Course"));
			if (!course.collegeId().equals(r.collegeId())) {
				throw ApiException.badRequest(course.name() + " is a course of another college");
			}
			if ((isNew || !r.courseId().equals(before.courseId())) && !course.active()) {
				throw ApiException.badRequest(course.name() + " is marked inactive");
			}
		}
		if (r.agentId() != null) {
			Ref agent = jdbc.sql("select name, active from agent where id = :id")
				.param("id", r.agentId())
				.query(Ref.class)
				.optional()
				.orElseThrow(() -> ApiException.notFound("Agent"));
			if ((isNew || !r.agentId().equals(before.agentId())) && !agent.active()) {
				throw ApiException.badRequest(agent.name() + " is marked inactive");
			}
		}
	}

	private void lock(Long id) {
		jdbc.sql("select id from student where id = :id for update")
			.param("id", id)
			.query(Long.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Student"));
	}

	private boolean exists(String sql, Long id) {
		return jdbc.sql("select exists (" + sql + ")").param("id", id).query(Boolean.class).single();
	}

	private static Map<String, Object> params(StudentRequest r) {
		Map<String, Object> params = new HashMap<>();
		params.put("admissionDate", r.admissionDate());
		params.put("name", r.name().strip());
		params.put("fatherName", Text.clean(r.fatherName()));
		params.put("phone", Text.clean(r.phone()));
		params.put("address", Text.clean(r.address()));
		params.put("collegeId", r.collegeId());
		params.put("courseId", r.courseId());
		params.put("applicationNo", Text.clean(r.applicationNo()));
		params.put("agentId", r.agentId());
		params.put("totalFee", r.totalFee());
		params.put("notes", Text.clean(r.notes()));
		return params;
	}

}
