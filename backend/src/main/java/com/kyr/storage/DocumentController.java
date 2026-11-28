package com.kyr.storage;

import com.kyr.security.CurrentUser;
import com.kyr.storage.DocumentStore.DocumentMeta;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Personal document locker backed by Cloud Storage for Firebase. */
@RestController
@RequestMapping("/api/documents")
@Validated
public class DocumentController {

    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final int MAX_FILES_PER_USER = 100;

    /** Allowed types, verified by magic bytes (the client-supplied Content-Type is not trusted). */
    private static final Map<String, byte[]> MAGIC = Map.of(
            "application/pdf", new byte[]{'%', 'P', 'D', 'F'},
            "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G'},
            "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});

    private final DocumentStore store;

    public DocumentController(DocumentStore store) { this.store = store; }

    @GetMapping
    public List<DocumentMeta> list() {
        return store.list(CurrentUser.require().uid());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentMeta upload(@RequestParam("file") MultipartFile file,
                               @RequestParam(value = "note", required = false) @Size(max = 300) String note) throws IOException {
        String uid = CurrentUser.require().uid();
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File must be between 1 byte and 10 MB");
        }
        if (store.list(uid).size() >= MAX_FILES_PER_USER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Document limit reached");
        }
        byte[] bytes = file.getBytes();
        String type = detectType(bytes);
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only PDF, PNG and JPEG files are allowed");
        }
        return store.save(uid, sanitize(file.getOriginalFilename()), type, bytes, note);
    }

    @GetMapping("/{id}/content")
    public ResponseEntity<byte[]> download(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String id) {
        var doc = store.get(CurrentUser.require().uid(), id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.meta().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(doc.meta().fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(doc.bytes());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String id) {
        return store.delete(CurrentUser.require().uid(), id)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    static String detectType(byte[] b) {
        outer:
        for (var e : MAGIC.entrySet()) {
            byte[] m = e.getValue();
            if (b.length < m.length) continue;
            for (int i = 0; i < m.length; i++) if (b[i] != m[i]) continue outer;
            return e.getKey();
        }
        return null;
    }

    static String sanitize(String name) {
        if (name == null || name.isBlank()) return "document";
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = base.replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        return base.length() > 120 ? base.substring(base.length() - 120) : base;
    }
}
