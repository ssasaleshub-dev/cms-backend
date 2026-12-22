package com.ssa.client.account;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import com.ssa.client.common.Db;
import com.ssa.client.common.Text;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Places that hold the business's money: cash locations and bank accounts. */
@Service
@Transactional
public class AccountService {

	public enum AccountType {

		CASH, BANK

	}

	public record AccountView(Long id, String name, String type, String bankName, String lastDigits,
			BigDecimal openingBalance, boolean active, String notes, BigDecimal balance) {
	}

	public record AccountRequest(@NotBlank @Size(max = 80) String name, @NotNull AccountType type,
			@Size(max = 80) String bankName,
			@Pattern(regexp = "\\d{4}", message = "Enter only the last 4 digits") String lastDigits,
			@NotNull @Digits(integer = 12, fraction = 2) BigDecimal openingBalance, @NotNull Boolean active,
			@Size(max = 500) String notes) {
	}

	/** Opening balance plus money in minus money out, ignoring cancelled entries. */
	public static final String BALANCE = """
			a.opening_balance
			+ coalesce((select sum(p.amount) from payment p where p.to_account_id = a.id and p.cancelled_at is null), 0)
			- coalesce((select sum(p.amount) from payment p where p.from_account_id = a.id and p.cancelled_at is null), 0)
			""";

	private static final String SELECT = "select a.id, a.name, a.type, a.bank_name, a.last_digits, a.opening_balance, "
			+ "a.active, a.notes, " + BALANCE + " as balance from account a";

	private static final String DUPLICATE = "An account with this name already exists";

	private final JdbcClient jdbc;

	private final AuditService audit;

	AccountService(JdbcClient jdbc, AuditService audit) {
		this.jdbc = jdbc;
		this.audit = audit;
	}

	@Transactional(readOnly = true)
	public List<AccountView> list() {
		return jdbc.sql(SELECT + " order by a.active desc, a.type, lower(a.name)").query(AccountView.class).list();
	}

	public AccountView create(AccountRequest body) {
		Long id = Db.unique(() -> jdbc.sql("""
				insert into account (name, type, bank_name, last_digits, opening_balance, active, notes)
				values (:name, :type, :bankName, :lastDigits, :openingBalance, :active, :notes) returning id
				""").params(params(body)).query(Long.class).single(), DUPLICATE);
		AccountView row = get(id);
		audit.record("CREATE", "ACCOUNT", id, "Added account " + row.name(), null, row);
		return row;
	}

	public AccountView update(Long id, AccountRequest body) {
		AccountView before = get(id);
		Map<String, Object> params = params(body);
		params.put("id", id);
		Db.unique(() -> jdbc.sql("""
				update account set name = :name, type = :type, bank_name = :bankName, last_digits = :lastDigits,
				opening_balance = :openingBalance, active = :active, notes = :notes where id = :id
				""").params(params).update(), DUPLICATE);
		AccountView after = get(id);
		audit.record("UPDATE", "ACCOUNT", id, "Edited account " + after.name(), before, after);
		return after;
	}

	@Transactional(readOnly = true)
	public AccountView get(Long id) {
		return jdbc.sql(SELECT + " where a.id = :id")
			.param("id", id)
			.query(AccountView.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Account"));
	}

	private static Map<String, Object> params(AccountRequest body) {
		Map<String, Object> params = new HashMap<>();
		params.put("name", body.name().strip());
		params.put("type", body.type().name());
		params.put("bankName", body.type() == AccountType.BANK ? Text.clean(body.bankName()) : null);
		params.put("lastDigits", body.type() == AccountType.BANK ? Text.clean(body.lastDigits()) : null);
		params.put("openingBalance", body.openingBalance());
		params.put("active", body.active());
		params.put("notes", Text.clean(body.notes()));
		return params;
	}

}
