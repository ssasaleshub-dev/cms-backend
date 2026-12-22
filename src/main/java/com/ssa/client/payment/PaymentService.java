package com.ssa.client.payment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Dates;
import com.ssa.client.common.Money;
import com.ssa.client.common.PageResponse;
import com.ssa.client.common.SqlWhere;
import com.ssa.client.common.Text;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ledger: every amount that comes in, goes out or moves between your own accounts. Entries
 * are never edited or deleted. A mistake is cancelled with a reason and entered again.
 */
@Service
@Transactional
public class PaymentService {

	enum Flow {

		IN, OUT, TRANSFER

	}

	enum Link {

		REQUIRED, OPTIONAL, NONE

	}

	public enum PaymentType {

		FEE_COLLECTED("Fee collected", Flow.IN, Link.REQUIRED, Link.NONE, Link.NONE),
		SERVICE_CHARGE("Service charge received", Flow.IN, Link.OPTIONAL, Link.OPTIONAL, Link.NONE),
		PAID_TO_COLLEGE("Paid to college", Flow.OUT, Link.OPTIONAL, Link.REQUIRED, Link.NONE),
		ADVANCE_TO_COLLEGE("Advance to college", Flow.OUT, Link.NONE, Link.REQUIRED, Link.NONE),
		AGENT_COMMISSION("Agent commission", Flow.OUT, Link.OPTIONAL, Link.NONE, Link.REQUIRED),
		TRANSFER("Transfer", Flow.TRANSFER, Link.NONE, Link.NONE, Link.NONE);

		final String label;

		final Flow flow;

		final Link student;

		final Link college;

		final Link agent;

		PaymentType(String label, Flow flow, Link student, Link college, Link agent) {
			this.label = label;
			this.flow = flow;
			this.student = student;
			this.college = college;
			this.agent = agent;
		}

	}

	public enum PaymentMode {

		CASH, BANK, UPI

	}

	/**
	 * Money in uses toAccountId, money out uses fromAccountId, and a transfer uses both. The
	 * counterparty is the other side's details, such as the payer's UPI ID or the college's bank.
	 */
	public record PaymentRequest(@NotNull LocalDate paymentDate,
			@NotNull @DecimalMin(value = "0.01", message = "Enter an amount above zero") @Digits(integer = 12,
					fraction = 2, message = "Use at most 2 decimal places") BigDecimal amount,
			@NotNull PaymentType type, @NotNull PaymentMode mode, Long fromAccountId, Long toAccountId,
			Long studentId, Long collegeId, Long agentId, @Size(max = 80) String referenceNo,
			@Size(max = 200) String counterparty, @Size(max = 500) String remarks) {
	}

	public record PaymentView(Long id, LocalDate paymentDate, BigDecimal amount, String type, String mode,
			Long fromAccountId, String fromAccountName, Long toAccountId, String toAccountName, Long studentId,
			String studentName, Long collegeId, String collegeName, Long agentId, String agentName,
			String referenceNo, String counterparty, String remarks, String createdBy, OffsetDateTime createdAt,
			OffsetDateTime cancelledAt, String cancelledBy, String cancelReason, long documents) {
	}

	public record PaymentPage(List<PaymentView> items, long total, int page, int pages, BigDecimal moneyIn,
			BigDecimal moneyOut) {
	}

	record AccountRef(Long id, String name, String type, boolean active) {

		boolean cash() {
			return "CASH".equals(type);
		}

	}

	record StudentRef(Long id, String name, Long collegeId, Long agentId) {
	}

	private static final String SELECT = """
			select p.id, p.payment_date, p.amount, p.type, p.mode, p.from_account_id, fa.name as from_account_name,
			p.to_account_id, ta.name as to_account_name, p.student_id, s.name as student_name, p.college_id,
			c.name as college_name, p.agent_id, a.name as agent_name, p.reference_no, p.counterparty, p.remarks,
			cu.username as created_by, p.created_at, p.cancelled_at, xu.username as cancelled_by, p.cancel_reason,
			(select count(*) from document d where d.payment_id = p.id) as documents
			from payment p
			left join account fa on fa.id = p.from_account_id
			left join account ta on ta.id = p.to_account_id
			left join student s on s.id = p.student_id
			left join college c on c.id = p.college_id
			left join agent a on a.id = p.agent_id
			join app_user cu on cu.id = p.created_by
			left join app_user xu on xu.id = p.cancelled_by
			""";

	static final String MONEY_IN = "p.type in ('FEE_COLLECTED', 'SERVICE_CHARGE')";

	static final String MONEY_OUT = "p.type in ('PAID_TO_COLLEGE', 'ADVANCE_TO_COLLEGE', 'AGENT_COMMISSION')";

	private final JdbcClient jdbc;

	private final AuditService audit;

	PaymentService(JdbcClient jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public PaymentPage list(String q, PaymentType type, PaymentMode mode, Long accountId, Long studentId,
			Long collegeId, Long agentId, LocalDate from, LocalDate to, boolean includeCancelled, int page,
			int size) {
		int pg = PageResponse.page(page);
		int sz = PageResponse.size(size);
		SqlWhere where = new SqlWhere()
			.and("position(:q in lower(coalesce(s.name, '') || ' ' || coalesce(p.reference_no, '') || ' '"
					+ " || coalesce(p.counterparty, '') || ' ' || coalesce(p.remarks, ''))) > 0", "q", Text.lower(q))
			.and("p.type = :type", "type", type)
			.and("p.mode = :mode", "mode", mode)
			.and("(p.from_account_id = :accountId or p.to_account_id = :accountId)", "accountId", accountId)
			.and("p.student_id = :studentId", "studentId", studentId)
			.and("(p.college_id = :collegeId or s.college_id = :collegeId)", "collegeId", collegeId)
			.and("(p.agent_id = :agentId or (s.agent_id = :agentId and p.type = 'FEE_COLLECTED'))", "agentId",
					agentId)
			.and("p.payment_date >= :from", "from", from)
			.and("p.payment_date <= :to", "to", to);
		String base = " from payment p left join student s on s.id = p.student_id";
		String visible = includeCancelled ? where.sql() : where.sql("p.cancelled_at is null");
		long total = jdbc.sql("select count(*)" + base + visible).params(where.params()).query(Long.class).single();
		// For one account, in and out are what entered and left it, transfers included
		String in = accountId != null ? "p.to_account_id = :accountId" : MONEY_IN;
		String out = accountId != null ? "p.from_account_id = :accountId" : MONEY_OUT;
		BigDecimal[] sums = jdbc
			.sql("select coalesce(sum(p.amount) filter (where " + in + "), 0), coalesce(sum(p.amount) filter (where "
					+ out + "), 0)" + base + where.sql("p.cancelled_at is null"))
			.params(where.params())
			.query((rs, n) -> new BigDecimal[] { rs.getBigDecimal(1), rs.getBigDecimal(2) })
			.single();
		List<PaymentView> items = jdbc
			.sql(SELECT + visible + " order by p.payment_date desc, p.id desc limit :limit offset :offset")
			.params(where.pageParams(pg, sz))
			.query(PaymentView.class)
			.list();
		PageResponse<PaymentView> paged = PageResponse.of(items, total, pg, sz);
		return new PaymentPage(items, total, pg, paged.pages(), sums[0], sums[1]);
	}

	@Transactional(readOnly = true)
	public List<PaymentView> forStudent(Long studentId) {
		return jdbc.sql(SELECT + " where p.student_id = :id order by p.payment_date desc, p.id desc")
			.param("id", studentId)
			.query(PaymentView.class)
			.list();
	}

	@Transactional(readOnly = true)
	public List<PaymentView> recent(int count) {
		return jdbc.sql(SELECT + " order by p.id desc limit :count")
			.param("count", count)
			.query(PaymentView.class)
			.list();
	}

	@Transactional(readOnly = true)
	public PaymentView get(Long id) {
		return jdbc.sql(SELECT + " where p.id = :id")
			.param("id", id)
			.query(PaymentView.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Payment"));
	}

	public PaymentView create(PaymentRequest r) {
		Dates.notInFuture(r.paymentDate(), "Payment date");
		PaymentType type = r.type();
		Long from = r.fromAccountId();
		Long to = r.toAccountId();
		switch (type.flow) {
			case IN -> {
				if (to == null) {
					throw ApiException.badRequest("Choose the account that received the money");
				}
				if (from != null) {
					throw ApiException.badRequest("Money received goes into one account. Leave From account empty.");
				}
			}
			case OUT -> {
				if (from == null) {
					throw ApiException.badRequest("Choose the account the money was paid from");
				}
				if (to != null) {
					throw ApiException.badRequest("Money paid out comes from one account. Leave To account empty.");
				}
			}
			case TRANSFER -> {
				if (from == null || to == null) {
					throw ApiException.badRequest("Choose both accounts for a transfer");
				}
				if (from.equals(to)) {
					throw ApiException.badRequest("Choose two different accounts");
				}
			}
		}
		AccountRef fromAccount = from == null ? null : account(from);
		AccountRef toAccount = to == null ? null : account(to);
		boolean cash = (fromAccount != null && fromAccount.cash()) || (toAccount != null && toAccount.cash());
		if (cash != (r.mode() == PaymentMode.CASH)) {
			throw ApiException.badRequest(cash ? "A cash account is used, so choose Cash as the mode"
					: "Only bank accounts are used, so choose Bank transfer or UPI as the mode");
		}

		Long studentId = r.studentId();
		Long collegeId = r.collegeId();
		Long agentId = r.agentId();
		if (studentId != null && type.student != Link.NONE) {
			// Locked, so the student's college and agent cannot change while this is saved
			StudentRef s = jdbc.sql("select id, name, college_id, agent_id from student where id = :id for update")
				.param("id", studentId)
				.query(StudentRef.class)
				.optional()
				.orElseThrow(() -> ApiException.notFound("Student"));
			if (type == PaymentType.PAID_TO_COLLEGE && collegeId == null) {
				collegeId = s.collegeId();
			}
			if (type == PaymentType.AGENT_COMMISSION && agentId == null) {
				agentId = s.agentId();
			}
			if (collegeId != null && !collegeId.equals(s.collegeId())) {
				throw ApiException.badRequest(s.name() + " studies at another college");
			}
			if (agentId != null && !agentId.equals(s.agentId())) {
				throw ApiException.badRequest(s.agentId() == null ? s.name() + " did not come through an agent"
						: s.name() + " came through another agent");
			}
		}
		check(type, type.student, studentId, "a student");
		check(type, type.college, collegeId, "a college");
		check(type, type.agent, agentId, "an agent");
		if (collegeId != null) {
			mustExist("college", collegeId, "College");
		}
		if (agentId != null) {
			mustExist("agent", agentId, "Agent");
		}

		Map<String, Object> params = new HashMap<>();
		params.put("paymentDate", r.paymentDate());
		params.put("amount", r.amount());
		params.put("type", type.name());
		params.put("mode", r.mode().name());
		params.put("fromAccountId", from);
		params.put("toAccountId", to);
		params.put("studentId", studentId);
		params.put("collegeId", collegeId);
		params.put("agentId", agentId);
		params.put("referenceNo", Text.clean(r.referenceNo()));
		params.put("counterparty", Text.clean(r.counterparty()));
		params.put("remarks", Text.clean(r.remarks()));
		params.put("createdBy", AuditService.currentUserId());
		Long id = jdbc.sql("""
				insert into payment (payment_date, amount, type, mode, from_account_id, to_account_id, student_id,
				college_id, agent_id, reference_no, counterparty, remarks, created_by)
				values (:paymentDate, :amount, :type, :mode, :fromAccountId, :toAccountId, :studentId, :collegeId,
				:agentId, :referenceNo, :counterparty, :remarks, :createdBy) returning id
				""").params(params).query(Long.class).single();
		PaymentView after = get(id);
		audit.record("CREATE", "PAYMENT", id, describe(after), null, after);
		return after;
	}

	public PaymentView cancel(Long id, String reason) {
		Boolean cancelled = jdbc.sql("select cancelled_at is not null from payment where id = :id for update")
			.param("id", id)
			.query(Boolean.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Payment"));
		if (cancelled) {
			throw ApiException.conflict("This payment is already cancelled");
		}
		PaymentView before = get(id);
		jdbc.sql("update payment set cancelled_at = now(), cancelled_by = :userId, cancel_reason = :reason where id = :id")
			.param("userId", AuditService.currentUserId())
			.param("reason", reason.strip())
			.param("id", id)
			.update();
		PaymentView after = get(id);
		audit.record("CANCEL", "PAYMENT", id, "Cancelled " + describe(before) + ". Reason: " + reason.strip(), before,
				after);
		return after;
	}

	private static String describe(PaymentView p) {
		String label = PaymentType.valueOf(p.type()).label;
		String party = p.studentName() != null ? p.studentName()
				: p.collegeName() != null ? p.collegeName() : p.agentName();
		String text = label + " " + Money.format(p.amount());
		return party == null ? text : text + " - " + party;
	}

	private static void check(PaymentType type, Link rule, Long id, String what) {
		if (rule == Link.REQUIRED && id == null) {
			throw ApiException.badRequest("Choose " + what);
		}
		if (rule == Link.NONE && id != null) {
			throw ApiException.badRequest(type.label + " cannot be linked to " + what);
		}
	}

	private AccountRef account(Long id) {
		AccountRef account = jdbc.sql("select id, name, type, active from account where id = :id")
			.param("id", id)
			.query(AccountRef.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Account"));
		if (!account.active()) {
			throw ApiException.badRequest(account.name() + " is marked inactive");
		}
		return account;
	}

	private void mustExist(String table, Long id, String what) {
		boolean found = jdbc.sql("select exists (select 1 from " + table + " where id = :id)")
			.param("id", id)
			.query(Boolean.class)
			.single();
		if (!found) {
			throw ApiException.notFound(what);
		}
	}

}
