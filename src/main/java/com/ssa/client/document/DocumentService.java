package com.ssa.client.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.ssa.client.audit.AuditService;
import com.ssa.client.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * Photos and scans of student documents and payment receipts. The files are kept in a private
 * folder, named by a random key, and are only served to signed-in users.
 */
@Service
@Transactional
public class DocumentService {

	public enum DocumentType {

		AADHAAR("Aadhaar"), ID_PROOF("ID proof"), PHOTO("photo"), APPLICATION_FORM("application form"),
		MARKSHEET("marksheet"), RECEIPT("receipt"), OTHER("document");

		final String label;

		DocumentType(String label) {
			this.label = label;
		}

	}

	public record DocumentView(Long id, Long studentId, Long paymentId, String docType, String originalName,
			String contentType, long sizeBytes, String uploadedBy, OffsetDateTime uploadedAt) {
	}

	public record StoredFile(DocumentView document, Path path) {
	}

	private static final String SELECT = """
			select d.id, d.student_id, d.payment_id, d.doc_type, d.original_name, d.content_type, d.size_bytes,
			u.username as uploaded_by, d.uploaded_at
			from document d join app_user u on u.id = d.uploaded_by
			""";

	private final JdbcClient jdbc;

	private final AuditService audit;

	private final Path dir;

	DocumentService(JdbcClient jdbc, AuditService audit, @Value("${app.files-dir}") String filesDir)
			throws IOException {
		this.jdbc = jdbc;
		this.audit = audit;
		this.dir = Path.of(filesDir).toAbsolutePath().normalize();
		Files.createDirectories(dir);
	}

	@Transactional(readOnly = true)
	public List<DocumentView> forStudent(Long studentId) {
		return jdbc.sql(SELECT + " where d.student_id = :id order by d.id")
			.param("id", studentId)
			.query(DocumentView.class)
			.list();
	}

	@Transactional(readOnly = true)
	public List<DocumentView> forPayment(Long paymentId) {
		return jdbc.sql(SELECT + " where d.payment_id = :id order by d.id")
			.param("id", paymentId)
			.query(DocumentView.class)
			.list();
	}

	public DocumentView uploadForStudent(Long studentId, DocumentType type, MultipartFile file) {
		String name = jdbc.sql("select name from student where id = :id")
			.param("id", studentId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Student"));
		DocumentView doc = save(studentId, null, type, file);
		audit.record("UPLOAD", "DOCUMENT", doc.id(), "Uploaded " + type.label + " of " + name, null, doc);
		return doc;
	}

	public DocumentView uploadForPayment(Long paymentId, MultipartFile file) {
		Boolean cancelled = jdbc.sql("select cancelled_at is not null from payment where id = :id")
			.param("id", paymentId)
			.query(Boolean.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Payment"));
		if (cancelled) {
			throw ApiException.conflict("This payment is cancelled");
		}
		DocumentView doc = save(null, paymentId, DocumentType.RECEIPT, file);
		audit.record("UPLOAD", "DOCUMENT", doc.id(), "Uploaded receipt of payment #" + paymentId, null, doc);
		return doc;
	}

	@Transactional(readOnly = true)
	public StoredFile open(Long id) {
		DocumentView doc = get(id);
		Path path = path(id);
		if (!Files.isRegularFile(path)) {
			throw ApiException.notFound("File");
		}
		return new StoredFile(doc, path);
	}

	public void delete(Long id) {
		DocumentView before = get(id);
		Path path = path(id);
		jdbc.sql("delete from document where id = :id").param("id", id).update();
		afterCommit(() -> deleteQuietly(path));
		audit.record("DELETE", "DOCUMENT", id, "Deleted " + before.originalName(), before, null);
	}

	private DocumentView save(Long studentId, Long paymentId, DocumentType type, MultipartFile file) {
		byte[] bytes;
		try {
			bytes = file.getBytes();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		if (bytes.length == 0) {
			throw ApiException.badRequest("The file is empty");
		}
		// Judged by the file's content, not by its name or what the browser says it is
		String contentType = detect(bytes);
		if (contentType == null) {
			throw ApiException.badRequest("Upload a photo (JPEG, PNG or WebP) or a PDF");
		}
		String key = UUID.randomUUID() + extension(contentType);
		Path path = dir.resolve(key);
		try {
			Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status != STATUS_COMMITTED) {
					deleteQuietly(path);
				}
			}
		});
		Long id = jdbc.sql("""
				insert into document (student_id, payment_id, doc_type, file_key, original_name, content_type,
				size_bytes, uploaded_by)
				values (:studentId, :paymentId, :docType, :key, :name, :contentType, :size, :userId) returning id
				""")
			.param("studentId", studentId, java.sql.Types.BIGINT)
			.param("paymentId", paymentId, java.sql.Types.BIGINT)
			.param("docType", type.name())
			.param("key", key)
			.param("name", safeName(file.getOriginalFilename(), extension(contentType)))
			.param("contentType", contentType)
			.param("size", (long) bytes.length)
			.param("userId", AuditService.currentUserId())
			.query(Long.class)
			.single();
		return get(id);
	}

	private DocumentView get(Long id) {
		return jdbc.sql(SELECT + " where d.id = :id")
			.param("id", id)
			.query(DocumentView.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Document"));
	}

	private Path path(Long id) {
		String key = jdbc.sql("select file_key from document where id = :id")
			.param("id", id)
			.query(String.class)
			.single();
		return dir.resolve(key);
	}

	static String detect(byte[] b) {
		if (starts(b, 0xFF, 0xD8, 0xFF)) {
			return "image/jpeg";
		}
		if (starts(b, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
			return "image/png";
		}
		if (starts(b, 'R', 'I', 'F', 'F') && b.length >= 12 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B'
				&& b[11] == 'P') {
			return "image/webp";
		}
		if (starts(b, '%', 'P', 'D', 'F', '-')) {
			return "application/pdf";
		}
		return null;
	}

	private static boolean starts(byte[] bytes, int... prefix) {
		if (bytes.length < prefix.length) {
			return false;
		}
		for (int i = 0; i < prefix.length; i++) {
			if ((bytes[i] & 0xFF) != prefix[i]) {
				return false;
			}
		}
		return true;
	}

	private static String extension(String contentType) {
		return switch (contentType) {
			case "image/jpeg" -> ".jpg";
			case "image/png" -> ".png";
			case "image/webp" -> ".webp";
			default -> ".pdf";
		};
	}

	/** Keeps only the file name, without folders or control characters. */
	static String safeName(String original, String extension) {
		String name = original == null ? "" : original.replaceAll(".*[/\\\\]", "");
		name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();
		if (name.isEmpty()) {
			name = "document" + extension;
		}
		return name.length() > 200 ? name.substring(name.length() - 200) : name;
	}

	private static void afterCommit(Runnable action) {
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				action.run();
			}
		});
	}

	private static void deleteQuietly(Path path) {
		try {
			Files.deleteIfExists(path);
		}
		catch (IOException e) {
			// A leftover file is harmless; it is no longer listed anywhere
		}
	}

}
