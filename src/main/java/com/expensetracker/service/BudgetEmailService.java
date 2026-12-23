package com.expensetracker.service;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Currency;
import java.util.Locale;

/** The email sent when a budget reaches 80% or 100% in a month. Failures are logged, never thrown. */
@Service
public class BudgetEmailService {

    private static final Logger logger = LoggerFactory.getLogger(BudgetEmailService.class);
    private static final Locale INDIA = new Locale("en", "IN");

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    @Autowired(required = false)
    public BudgetEmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    static String subject(String categoryName, int threshold, YearMonth month) {
        return categoryName + " budget: " + threshold + "% used in " + month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    static String money(BigDecimal amount, String currencyCode) {
        NumberFormat f = NumberFormat.getCurrencyInstance(INDIA);
        try {
            f.setCurrency(Currency.getInstance(currencyCode == null ? "INR" : currencyCode));
        } catch (IllegalArgumentException e) {
            f.setCurrency(Currency.getInstance("INR"));
        }
        return f.format(amount);
    }

    static String body(String categoryName, int threshold, YearMonth month, BigDecimal spent, BigDecimal limit, String currencyCode) {
        String name = HtmlUtils.htmlEscape(categoryName);
        String monthName = month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear();
        String headline = threshold >= 100 ? "You have used your whole " + name + " budget for " + monthName
                : "You have used " + threshold + "% of your " + name + " budget for " + monthName;
        BigDecimal left = limit.subtract(spent).max(BigDecimal.ZERO);
        return "<html><body style=\"font-family: Arial, sans-serif; color: #222;\">"
                + "<p style=\"font-size: 16px;\">" + headline + ".</p>"
                + "<p>Spent " + money(spent, currencyCode) + " of " + money(limit, currencyCode)
                + (left.signum() > 0 ? ", " + money(left, currencyCode) + " left." : ".") + "</p>"
                + "<p style=\"color: #666; font-size: 12px;\">You get this once per budget each time it reaches 80% or 100% in a month. "
                + "Turn these emails off in Expense Tracker under Profile.</p>"
                + "</body></html>";
    }

    public void send(String toEmail, String categoryName, int threshold, YearMonth month, BigDecimal spent,
                     BigDecimal limit, String currencyCode) {
        String subject = subject(categoryName, threshold, month);
        if (mailSender == null) {
            logger.info("Budget email not sent (mail is not configured): {}", subject);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(toEmail);
            helper.setSubject("Expense Tracker: " + subject);
            helper.setText(body(categoryName, threshold, month, spent, limit, currencyCode), true);
            mailSender.send(message);
            logger.info("Budget email sent: {}", subject);
        } catch (Exception e) {
            logger.warn("Budget email failed ({}): {}", subject, e.getMessage());
        }
    }
}
