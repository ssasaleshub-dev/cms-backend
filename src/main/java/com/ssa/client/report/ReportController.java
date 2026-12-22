package com.ssa.client.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.ssa.client.account.AccountService;
import com.ssa.client.account.AccountService.AccountView;
import com.ssa.client.common.Dates;
import com.ssa.client.payment.PaymentService;
import com.ssa.client.payment.PaymentService.PaymentView;
import com.ssa.client.student.StudentService;
import com.ssa.client.student.StudentService.StudentRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Totals worked out from the ledger every time, so they always match the entries. */
@RestController
class ReportController {

	/** Net is fees and service charges in, minus payments to colleges and agents. */
	record Totals(BigDecimal feesCollected, BigDecimal serviceCharge, BigDecimal paidToColleges,
			BigDecimal agentCommission, BigDecimal net) {
	}

	record Dashboard(long admissionsThisMonth, long admissionsTotal, Totals thisMonth, Totals overall,
			BigDecimal cashInHand, BigDecimal inBank, List<AccountView> accounts, List<PaymentView> recentPayments,
			List<StudentRow> recentAdmissions) {
	}

	record CollegeReport(Long id, String name, boolean active, long admissions, BigDecimal feesCollected,
			BigDecimal paidToCollege, BigDecimal advances, BigDecimal serviceCharge) {
	}

	record AgentReport(Long id, String name, boolean active, long admissions, BigDecimal feesCollected,
			BigDecimal commissionPaid) {
	}

	record Period(LocalDate from, LocalDate to, Totals totals) {
	}

	private static final String PAID = "p.cancelled_at is null and p.payment_date between :from and :to";

	private final JdbcClient jdbc;

	private final AccountService accounts;

	private final PaymentService payments;

	private final StudentService students;

	ReportController(JdbcClient jdbc, AccountService accounts, PaymentService payments, StudentService students) {
		this.jdbc = jdbc;
		this.accounts = accounts;
		this.payments = payments;
		this.students = students;
	}

	@GetMapping("/api/dashboard")
	@Transactional(readOnly = true)
	public Dashboard dashboard() {
		LocalDate today = Dates.today();
		LocalDate monthStart = today.withDayOfMonth(1);
		List<AccountView> all = accounts.list();
		BigDecimal cash = sum(all, true);
		BigDecimal bank = sum(all, false);
		return new Dashboard(admissions(monthStart, today), admissions(null, null), totals(monthStart, today),
				totals(null, null), cash, bank, all, payments.recent(8),
				students.search("", null, null, null, null, null, 0, 5).items());
	}

	@GetMapping("/api/reports/totals")
	@Transactional(readOnly = true)
	public Period period(@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to) {
		return new Period(from, to, totals(from, to));
	}

	@GetMapping("/api/reports/colleges")
	@Transactional(readOnly = true)
	public List<CollegeReport> colleges(@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to) {
		return jdbc.sql("""
				select c.id, c.name, c.active,
				(select count(*) from student s where s.college_id = c.id
				and s.admission_date between :from and :to) as admissions,
				(select coalesce(sum(p.amount), 0) from payment p join student s on s.id = p.student_id
				where s.college_id = c.id and p.type = 'FEE_COLLECTED' and %1$s) as fees_collected,
				(select coalesce(sum(p.amount), 0) from payment p
				where p.college_id = c.id and p.type = 'PAID_TO_COLLEGE' and %1$s) as paid_to_college,
				(select coalesce(sum(p.amount), 0) from payment p
				where p.college_id = c.id and p.type = 'ADVANCE_TO_COLLEGE' and %1$s) as advances,
				(select coalesce(sum(p.amount), 0) from payment p
				where p.college_id = c.id and p.type = 'SERVICE_CHARGE' and %1$s) as service_charge
				from college c order by lower(c.name)
				""".formatted(PAID))
			.param("from", Dates.orEarliest(from))
			.param("to", Dates.orLatest(to))
			.query(CollegeReport.class)
			.list();
	}

	@GetMapping("/api/reports/agents")
	@Transactional(readOnly = true)
	public List<AgentReport> agents(@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to) {
		return jdbc.sql("""
				select a.id, a.name, a.active,
				(select count(*) from student s where s.agent_id = a.id
				and s.admission_date between :from and :to) as admissions,
				(select coalesce(sum(p.amount), 0) from payment p join student s on s.id = p.student_id
				where s.agent_id = a.id and p.type = 'FEE_COLLECTED' and %1$s) as fees_collected,
				(select coalesce(sum(p.amount), 0) from payment p
				where p.agent_id = a.id and p.type = 'AGENT_COMMISSION' and %1$s) as commission_paid
				from agent a order by lower(a.name)
				""".formatted(PAID))
			.param("from", Dates.orEarliest(from))
			.param("to", Dates.orLatest(to))
			.query(AgentReport.class)
			.list();
	}

	private long admissions(LocalDate from, LocalDate to) {
		return jdbc.sql("select count(*) from student where admission_date between :from and :to")
			.param("from", Dates.orEarliest(from))
			.param("to", Dates.orLatest(to))
			.query(Long.class)
			.single();
	}

	private Totals totals(LocalDate from, LocalDate to) {
		return jdbc.sql("""
				select coalesce(sum(p.amount) filter (where p.type = 'FEE_COLLECTED'), 0),
				coalesce(sum(p.amount) filter (where p.type = 'SERVICE_CHARGE'), 0),
				coalesce(sum(p.amount) filter (where p.type in ('PAID_TO_COLLEGE', 'ADVANCE_TO_COLLEGE')), 0),
				coalesce(sum(p.amount) filter (where p.type = 'AGENT_COMMISSION'), 0)
				from payment p where
				""" + PAID)
			.param("from", Dates.orEarliest(from))
			.param("to", Dates.orLatest(to))
			.query((rs, n) -> {
				BigDecimal fees = rs.getBigDecimal(1);
				BigDecimal service = rs.getBigDecimal(2);
				BigDecimal colleges = rs.getBigDecimal(3);
				BigDecimal agents = rs.getBigDecimal(4);
				return new Totals(fees, service, colleges, agents, fees.add(service).subtract(colleges).subtract(agents));
			})
			.single();
	}

	private static BigDecimal sum(List<AccountView> accounts, boolean cash) {
		return accounts.stream()
			.filter(a -> "CASH".equals(a.type()) == cash)
			.map(AccountView::balance)
			.reduce(BigDecimal.ZERO, BigDecimal::add);
	}

}
