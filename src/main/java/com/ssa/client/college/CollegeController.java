package com.ssa.client.college;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Db;
import com.ssa.client.common.Text;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class CollegeController {

	record CourseView(Long id, Long collegeId, String name, boolean active) {
	}

	record CollegeRow(Long id, String name, String city, String contactPerson, String phone, boolean active) {
	}

	record CollegeView(Long id, String name, String city, String contactPerson, String phone, boolean active,
			List<CourseView> courses) {
	}

	record CollegeRequest(@NotBlank @Size(max = 160) String name, @Size(max = 80) String city,
			@Size(max = 120) String contactPerson, @Size(max = 20) String phone, @NotNull Boolean active) {
	}

	record CourseRequest(@NotBlank @Size(max = 160) String name, @NotNull Boolean active) {
	}

	private static final String DUPLICATE_COLLEGE = "A college with this name already exists";

	private static final String DUPLICATE_COURSE = "This college already has a course with this name";

	private final JdbcClient jdbc;

	private final AuditService audit;

	CollegeController(JdbcClient jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	@GetMapping("/colleges")
	@Transactional(readOnly = true)
	public List<CollegeView> list() {
		Map<Long, List<CourseView>> courses = jdbc
			.sql("select id, college_id, name, active from course order by lower(name)")
			.query(CourseView.class)
			.list()
			.stream()
			.collect(Collectors.groupingBy(CourseView::collegeId));
		return jdbc.sql("select id, name, city, contact_person, phone, active from college order by lower(name)")
			.query(CollegeRow.class)
			.list()
			.stream()
			.map(c -> new CollegeView(c.id(), c.name(), c.city(), c.contactPerson(), c.phone(), c.active(),
					courses.getOrDefault(c.id(), List.of())))
			.toList();
	}

	@PostMapping("/colleges")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public CollegeRow create(@Valid @RequestBody CollegeRequest body) {
		Long id = Db.unique(() -> jdbc.sql("""
				insert into college (name, city, contact_person, phone, active)
				values (:name, :city, :contactPerson, :phone, :active) returning id
				""").params(collegeParams(body)).query(Long.class).single(), DUPLICATE_COLLEGE);
		CollegeRow row = college(id);
		audit.record("CREATE", "COLLEGE", id, "Added college " + row.name(), null, row);
		return row;
	}

	@PutMapping("/colleges/{id}")
	@Transactional
	public CollegeRow update(@PathVariable Long id, @Valid @RequestBody CollegeRequest body) {
		CollegeRow before = college(id);
		Map<String, Object> params = collegeParams(body);
		params.put("id", id);
		Db.unique(() -> jdbc.sql("""
				update college set name = :name, city = :city, contact_person = :contactPerson, phone = :phone,
				active = :active where id = :id
				""").params(params).update(), DUPLICATE_COLLEGE);
		CollegeRow after = college(id);
		audit.record("UPDATE", "COLLEGE", id, "Edited college " + after.name(), before, after);
		return after;
	}

	@PostMapping("/colleges/{id}/courses")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	public CourseView addCourse(@PathVariable Long id, @Valid @RequestBody CourseRequest body) {
		CollegeRow college = college(id);
		Long courseId = Db.unique(() -> jdbc
			.sql("insert into course (college_id, name, active) values (:collegeId, :name, :active) returning id")
			.param("collegeId", id)
			.param("name", body.name().strip())
			.param("active", body.active())
			.query(Long.class)
			.single(), DUPLICATE_COURSE);
		CourseView row = course(courseId);
		audit.record("CREATE", "COURSE", courseId, "Added course " + row.name() + " at " + college.name(), null, row);
		return row;
	}

	@PutMapping("/courses/{id}")
	@Transactional
	public CourseView updateCourse(@PathVariable Long id, @Valid @RequestBody CourseRequest body) {
		CourseView before = course(id);
		Db.unique(() -> jdbc.sql("update course set name = :name, active = :active where id = :id")
			.param("name", body.name().strip())
			.param("active", body.active())
			.param("id", id)
			.update(), DUPLICATE_COURSE);
		CourseView after = course(id);
		audit.record("UPDATE", "COURSE", id, "Edited course " + after.name(), before, after);
		return after;
	}

	private static Map<String, Object> collegeParams(CollegeRequest body) {
		Map<String, Object> params = new java.util.HashMap<>();
		params.put("name", body.name().strip());
		params.put("city", Text.clean(body.city()));
		params.put("contactPerson", Text.clean(body.contactPerson()));
		params.put("phone", Text.clean(body.phone()));
		params.put("active", body.active());
		return params;
	}

	private CollegeRow college(Long id) {
		return jdbc.sql("select id, name, city, contact_person, phone, active from college where id = :id")
			.param("id", id)
			.query(CollegeRow.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("College"));
	}

	private CourseView course(Long id) {
		return jdbc.sql("select id, college_id, name, active from course where id = :id")
			.param("id", id)
			.query(CourseView.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Course"));
	}

}
