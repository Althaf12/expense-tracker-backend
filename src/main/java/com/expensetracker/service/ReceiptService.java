package com.expensetracker.service;

import com.expensetracker.dto.ReceiptView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.ExpenseReceipt;
import com.expensetracker.repository.ExpenseReceiptRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Photos and PDFs of receipts and warranty cards, stored in the database. The browser compresses photos first; here the bytes
 * themselves decide the type, never the name or the type the upload claims.
 */
@Service
public class ReceiptService {

    public static final int MAX_BYTES = 1024 * 1024;
    public static final int MAX_PER_EXPENSE = 5;
    private static final Set<String> KINDS = Set.of("RECEIPT", "WARRANTY");

    public record ReceiptFile(Integer id, String contentType, byte[] data) {}

    private final ExpenseReceiptRepository receipts;
    private final Owned owned;

    public ReceiptService(ExpenseReceiptRepository receipts, Owned owned) {
        this.receipts = receipts;
        this.owned = owned;
    }

    /** JPEG, PNG, WebP or PDF by their first bytes; empty when it is none of them. */
    static Optional<String> sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return Optional.of("image/jpeg");
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return Optional.of("image/png");
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return Optional.of("image/webp");
        if (b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return Optional.of("application/pdf");
        return Optional.empty();
    }

    @Transactional
    @CacheEvict(cacheNames = "expenses", allEntries = true)
    public ReceiptView add(String userId, Integer expenseId, String kind, MultipartFile file) {
        owned.expense(userId, expenseId);
        if (!KINDS.contains(kind)) throw new BadRequestException("An attachment is a RECEIPT or a WARRANTY");
        byte[] data;
        try {
            data = file == null ? new byte[0] : file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("The file could not be read");
        }
        if (data.length == 0) throw new BadRequestException("Choose a photo or PDF to attach");
        if (data.length > MAX_BYTES) throw new BadRequestException("An attachment can be at most 1 MB");
        String type = sniff(data).orElseThrow(() -> new BadRequestException("Attachments must be JPEG, PNG, WebP or PDF"));
        if (receipts.countByExpensesId(expenseId) >= MAX_PER_EXPENSE) {
            throw new BadRequestException("An expense can have at most " + MAX_PER_EXPENSE + " attachments");
        }
        ExpenseReceipt r = new ExpenseReceipt();
        r.setExpensesId(expenseId);
        r.setUserId(userId);
        r.setKind(kind);
        r.setContentType(type);
        r.setSizeBytes(data.length);
        r.setData(data);
        r.setCreatedAt(LocalDateTime.now());
        ExpenseReceipt saved = receipts.save(r);
        return new ReceiptView(saved.getReceiptId(), expenseId, kind, type, data.length, saved.getCreatedAt());
    }

    public List<ReceiptView> list(String userId, Integer expenseId) {
        owned.expense(userId, expenseId);
        List<ReceiptView> out = new ArrayList<>();
        for (Object[] row : receipts.listFor(expenseId)) {
            out.add(new ReceiptView((Integer) row[0], (Integer) row[1], (String) row[2], (String) row[3], (Integer) row[4], (LocalDateTime) row[5]));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public ReceiptFile get(String userId, Integer receiptId) {
        ExpenseReceipt r = receipts.findByReceiptIdAndUserId(receiptId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Receipt not found"));
        return new ReceiptFile(r.getReceiptId(), r.getContentType(), r.getData());
    }

    @Transactional
    @CacheEvict(cacheNames = "expenses", allEntries = true)
    public void delete(String userId, Integer receiptId) {
        if (receipts.deleteOwned(receiptId, userId) == 0) throw new ResourceNotFoundException("Receipt not found");
    }

    /** Number of receipts per expense; expenses without any are absent. */
    public Map<Integer, Integer> countsFor(Collection<Integer> expenseIds) {
        if (expenseIds == null || expenseIds.isEmpty()) return Map.of();
        Map<Integer, Integer> out = new HashMap<>();
        for (Object[] row : receipts.countsFor(expenseIds)) out.put((Integer) row[0], ((Long) row[1]).intValue());
        return out;
    }
}
