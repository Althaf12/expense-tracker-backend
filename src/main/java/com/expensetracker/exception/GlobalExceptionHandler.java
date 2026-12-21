package com.expensetracker.exception;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Map<String, Object>> handleForbidden(ForbiddenException ex, WebRequest request) {
        logger.warn("Refused: {} {}", request.getDescription(false), ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.FORBIDDEN);
    }

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<Map<String, Object>> handleValidationException(ValidationException ex, WebRequest request) {
        logger.warn("Validation error: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleResourceNotFoundException(ResourceNotFoundException ex, WebRequest request) {
        logger.warn("Resource not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleUserNotFoundException(UserNotFoundException ex, WebRequest request) {
        logger.warn("User not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(MonthlyBalanceNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleMonthlyBalanceNotFoundException(MonthlyBalanceNotFoundException ex, WebRequest request) {
        logger.warn("Monthly balance not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(ExpenseAdjustmentNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleExpenseAdjustmentNotFoundException(ExpenseAdjustmentNotFoundException ex, WebRequest request) {
        logger.warn("Expense adjustment not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(InvalidAdjustmentTypeException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidAdjustmentTypeException(InvalidAdjustmentTypeException ex, WebRequest request) {
        logger.warn("Invalid adjustment type: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(InvalidAdjustmentStatusException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidAdjustmentStatusException(InvalidAdjustmentStatusException ex, WebRequest request) {
        logger.warn("Invalid adjustment status: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(InvalidExpenseAmountException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidExpenseAmountException(InvalidExpenseAmountException ex, WebRequest request) {
        logger.warn("Invalid expense amount: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(InvalidExpenseDateException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidExpenseDateException(InvalidExpenseDateException ex, WebRequest request) {
        logger.warn("Invalid expense date: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(AdjustmentAmountExceedsExpenseException.class)
    public ResponseEntity<Map<String, Object>> handleAdjustmentAmountExceedsExpenseException(AdjustmentAmountExceedsExpenseException ex, WebRequest request) {
        logger.warn("Adjustment amount exceeds expense: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(InvalidShowHideInfoException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidShowHideInfoException(InvalidShowHideInfoException ex, WebRequest request) {
        logger.warn("Invalid showHideInfo value: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(UserExpensesEstimatesNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleUserExpensesEstimatesNotFoundException(UserExpensesEstimatesNotFoundException ex, WebRequest request) {
        logger.warn("User expenses estimate not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(UserCreditCardEstimatesNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleUserCreditCardEstimatesNotFoundException(UserCreditCardEstimatesNotFoundException ex, WebRequest request) {
        logger.warn("User credit card estimate not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(IncomeEstimatesNotFoundException.class)
    public ResponseEntity<Map<String, Object>> handleIncomeEstimatesNotFoundException(IncomeEstimatesNotFoundException ex, WebRequest request) {
        logger.warn("Income estimate not found: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.NOT_FOUND);
    }
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequestException(BadRequestException ex, WebRequest request) {
        logger.warn("Bad request: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(BankStatementProcessingException.class)
    public ResponseEntity<Map<String, Object>> handleBankStatementProcessingException(BankStatementProcessingException ex, WebRequest request) {
        logger.warn("Bank statement processing error: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY);
    }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex, WebRequest request) {
        logger.warn("Upload size exceeded: {}", ex.getMessage());
        return buildErrorResponse("Uploaded file exceeds the maximum allowed size.", HttpStatus.PAYLOAD_TOO_LARGE);
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgumentException(IllegalArgumentException ex, WebRequest request) {
        logger.warn("Illegal argument: {}", ex.getMessage());
        return buildErrorResponse(ex.getMessage(), HttpStatus.BAD_REQUEST);
    }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGenericException(Exception ex, WebRequest request) {
        // Client mistakes that Spring itself raises (wrong method, unknown path, missing parameter,
        // unreadable or wrongly typed input) keep their 4xx status instead of becoming a 500
        if (ex instanceof org.springframework.web.ErrorResponse er && er.getStatusCode().is4xxClientError()) {
            HttpStatus status = HttpStatus.valueOf(er.getStatusCode().value());
            logger.warn("Client error {}: {}", status.value(), ex.getMessage());
            return buildErrorResponse(status.getReasonPhrase(), status);
        }
        if (ex instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || ex instanceof org.springframework.beans.TypeMismatchException) {
            logger.warn("Unreadable request: {}", ex.getMessage());
            return buildErrorResponse("The request could not be read", HttpStatus.BAD_REQUEST);
        }
        logger.error("Unexpected error occurred: {}", ex.getMessage(), ex);
        return buildErrorResponse("An unexpected error occurred. Please try again later.", HttpStatus.INTERNAL_SERVER_ERROR);
    }
    private ResponseEntity<Map<String, Object>> buildErrorResponse(String message, HttpStatus status) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", message);
        return new ResponseEntity<>(body, status);
    }
}
