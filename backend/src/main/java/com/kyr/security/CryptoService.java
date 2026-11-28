package com.kyr.security;

import com.kyr.config.KyrProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Application-level AES-256-GCM encryption for sensitive fields (chat text) stored in Firestore.
 * Firestore already encrypts at rest; this adds a second layer so that database exports or
 * console access do not reveal what users told the assistant. The user id is bound as
 * associated data so a ciphertext cannot be moved to another user's record.
 */
@Service
public class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);
    private static final String PREFIX = "enc:v1:";
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public CryptoService(KyrProperties props) {
        String b64 = props.security().dataEncryptionKey();
        SecretKeySpec k = null;
        if (b64 != null && !b64.isBlank()) {
            byte[] raw = Base64.getDecoder().decode(b64.trim());
            if (raw.length != 32) throw new IllegalStateException("KYR_DATA_KEY must be 32 bytes (base64)");
            k = new SecretKeySpec(raw, "AES");
        } else {
            log.warn("KYR_DATA_KEY not set: chat messages will be stored without application-level encryption.");
        }
        this.key = k;
    }

    public String encrypt(String plain, String uid) {
        if (key == null || plain == null) return plain;
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            c.updateAAD(uid.getBytes(StandardCharsets.UTF_8));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return PREFIX + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (Exception e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String stored, String uid) {
        if (stored == null || !stored.startsWith(PREFIX)) return stored;
        if (key == null) return "[encrypted]";
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
            c.updateAAD(uid.getBytes(StandardCharsets.UTF_8));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("Could not decrypt a stored message");
            return "[unreadable]";
        }
    }
}
