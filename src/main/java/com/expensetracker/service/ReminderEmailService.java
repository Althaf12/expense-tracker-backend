package com.expensetracker.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Service responsible for sending monthly cycle reminder emails to users.
 *
 * <p>Reminds users to update their expenses, incomes, and estimates one day
 * before their monthly cycle end date so that the balance is accurate when
 * the new cycle begins.</p>
 */
@Service
public class ReminderEmailService {

    private static final Logger logger = LoggerFactory.getLogger(ReminderEmailService.class);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMMM d, yyyy");

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String fromEmail;

    @Autowired(required = false)
    public ReminderEmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    /**
     * Returns {@code true} if the mail service is configured and available.
     */
    public boolean isMailServiceAvailable() {
        return mailSender != null;
    }

    /**
     * Sends a monthly cycle reminder email to the given user.
     *
     * @param toEmail       the recipient email address (userId)
     * @param cycleEndDate  the effective cycle-end date (tomorrow from the scheduler's perspective)
     */
    public void sendCycleReminderEmail(String toEmail, LocalDate cycleEndDate) throws MessagingException {
        if (mailSender == null) {
            throw new IllegalStateException("Mail service is not configured");
        }

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        helper.setFrom(fromEmail);
        helper.setTo(toEmail);
        helper.setSubject("Expense Tracker — Your monthly cycle ends tomorrow (" + cycleEndDate.format(DATE_FORMATTER) + ")");
        helper.setText(buildEmailBody(cycleEndDate), true);

        mailSender.send(message);
        logger.info("Cycle reminder email sent to: {} for cycle end date: {}", toEmail, cycleEndDate);
    }

    private String buildEmailBody(LocalDate cycleEndDate) {
        String formattedDate = cycleEndDate.format(DATE_FORMATTER);
        StringBuilder body = new StringBuilder();
        body.append("<html><body style=\"font-family: Arial, sans-serif; color: #333;\">");
        body.append("<h2 style=\"color: #4A90E2;\">Monthly Cycle Ending Tomorrow</h2>");
        body.append("<p>Hi,</p>");
        body.append("<p>This is a friendly reminder that your <strong>monthly expense cycle ends tomorrow, ")
                .append(formattedDate)
                .append("</strong>.</p>");
        body.append("<p>To keep your balance accurate for the upcoming cycle, please make sure you have updated:</p>");
        body.append("<ul>");
        body.append("<li><strong>Expenses</strong> — ensure all your spending is recorded.</li>");
        body.append("<li><strong>Income</strong> — confirm that all income entries are up to date.</li>");
        body.append("<li><strong>Estimates</strong> — review your income and expense estimates for the next cycle.</li>");
        body.append("</ul>");
        body.append("<p>Keeping these up to date ensures your monthly balance snapshot is accurate when the new cycle begins.</p>");
        body.append("<br>");
        body.append("<p>Best regards,<br><strong>Expense Tracker Team</strong></p>");
        body.append("<hr style=\"border: none; border-top: 1px solid #eee;\"/>");
        body.append("<p style=\"font-size: 12px; color: #999;\">This is an automated reminder from Expense Tracker. Please do not reply to this email.</p>");
        body.append("</body></html>");
        return body.toString();
    }
}
