package com.expensetracker.service;

import com.expensetracker.exception.BankStatementProcessingException;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.UserPreferencesRepository;
import org.junit.jupiter.api.Test;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BankStatementPasswordServiceTest {

    private static final String KEY = "a-test-key-that-is-not-a-real-one";

    /** A repository that keeps preferences in a map; only the two methods the service uses work. */
    private final Map<String, UserPreferences> rows = new HashMap<>();
    private final UserPreferencesRepository repo = (UserPreferencesRepository) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[]{UserPreferencesRepository.class}, (p, m, args) -> switch (m.getName()) {
                case "findByUserId" -> Optional.ofNullable(rows.get((String) args[0]));
                case "save" -> { UserPreferences u = (UserPreferences) args[0]; rows.put(u.getUserId(), u); yield u; }
                default -> throw new UnsupportedOperationException(m.getName());
            });
    private final BankStatementPasswordService service = new BankStatementPasswordService(KEY, repo);

    @Test
    void storesWithGcmAndReadsBack() {
        service.storePassword("user-a", "statement-pass");
        String stored = rows.get("user-a").getBankStatementPassword();
        assertTrue(stored.startsWith("v2:"));
        assertFalse(stored.contains("statement-pass"));
        assertEquals("statement-pass", service.getDecryptedPassword("user-a"));
    }

    @Test
    void aValueCopiedToAnotherUserDoesNotDecrypt() {
        service.storePassword("user-a", "statement-pass");
        UserPreferences other = new UserPreferences();
        other.setUserId("user-b");
        other.setBankStatementPassword(rows.get("user-a").getBankStatementPassword());
        rows.put("user-b", other);
        assertThrows(BankStatementProcessingException.class, () -> service.getDecryptedPassword("user-b"));
    }

    @Test
    void oldCbcValueIsReadAndUpgraded() throws Exception {
        byte[] padded = new byte[32];
        byte[] raw = KEY.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(raw, 0, padded, 0, Math.min(raw.length, 32));
        byte[] iv = new byte[16];
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(padded, "AES"), new IvParameterSpec(iv));
        byte[] ct = c.doFinal("old-pass".getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[16 + ct.length];
        System.arraycopy(ct, 0, combined, 16, ct.length);

        UserPreferences prefs = new UserPreferences();
        prefs.setUserId("user-a");
        prefs.setBankStatementPassword(Base64.getEncoder().encodeToString(combined));
        rows.put("user-a", prefs);

        assertEquals("old-pass", service.getDecryptedPassword("user-a"));
        assertTrue(rows.get("user-a").getBankStatementPassword().startsWith("v2:"));
        assertEquals("old-pass", service.getDecryptedPassword("user-a"));
    }
}
