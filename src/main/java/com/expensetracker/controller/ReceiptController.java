package com.expensetracker.controller;

import com.expensetracker.dto.ReceiptView;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.ReceiptService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Receipts and warranty cards of the signed-in user's expenses. */
@RestController
@RequestMapping("/api")
public class ReceiptController {

    private final ReceiptService service;

    public ReceiptController(ReceiptService service) {
        this.service = service;
    }

    @PostMapping(value = "/expenses/{expenseId}/receipts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ReceiptView> add(@PathVariable Integer expenseId, @RequestParam("file") MultipartFile file,
                                           @RequestParam(value = "kind", defaultValue = "RECEIPT") String kind) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(UserScope.requireCurrentUserId(), expenseId, kind, file));
    }

    @GetMapping("/expenses/{expenseId}/receipts")
    public List<ReceiptView> list(@PathVariable Integer expenseId) {
        return service.list(UserScope.requireCurrentUserId(), expenseId);
    }

    /** Images open in place; PDFs download, so a crafted PDF never renders on this site's origin. */
    @GetMapping("/receipts/{receiptId}")
    public ResponseEntity<byte[]> get(@PathVariable Integer receiptId) {
        ReceiptService.ReceiptFile file = service.get(UserScope.requireCurrentUserId(), receiptId);
        boolean pdf = "application/pdf".equals(file.contentType());
        ContentDisposition disposition = (pdf ? ContentDisposition.attachment() : ContentDisposition.inline())
                .filename("receipt-" + file.id() + (pdf ? ".pdf" : extension(file.contentType()))).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .body(file.data());
    }

    @DeleteMapping("/receipts/{receiptId}")
    public ResponseEntity<Void> delete(@PathVariable Integer receiptId) {
        service.delete(UserScope.requireCurrentUserId(), receiptId);
        return ResponseEntity.noContent().build();
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }
}
