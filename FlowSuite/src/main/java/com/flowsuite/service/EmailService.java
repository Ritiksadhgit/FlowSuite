package com.flowsuite.service;

import com.flowsuite.config.MailProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final MailProperties mailProperties;

    private final Map<String, Instant> recentDeliveries = new ConcurrentHashMap<>();

    @Async("notificationTaskExecutor")
    public void sendEmailAsync(String toEmail, EmailTemplateService.RenderedEmail template, String deduplicationKey) {
        sendEmailSync(toEmail, template, deduplicationKey);
    }

    public boolean sendEmailSync(
            String toEmail,
            EmailTemplateService.RenderedEmail template,
            String deduplicationKey
    ) {
        if (!StringUtils.hasText(toEmail) || template == null) {
            return false;
        }
        if (!mailProperties.isEnabled()) {
            log.debug("Email delivery disabled; skipping subject='{}'", template.subject());
            return false;
        }

        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            log.warn("No JavaMailSender bean configured (check MAIL_HOST); skipping email subject='{}'",
                    template.subject());
            return false;
        }
        if (mailSender instanceof JavaMailSenderImpl senderImpl && !StringUtils.hasText(senderImpl.getHost())) {
            log.warn("SMTP host is not configured (check MAIL_HOST); skipping email subject='{}'",
                    template.subject());
            return false;
        }

        if (StringUtils.hasText(deduplicationKey) && !claimDeduplicationSlot(deduplicationKey)) {
            log.info("Skipped duplicate email delivery dedupKey={} subject='{}'",
                    deduplicationKey, template.subject());
            return false;
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(StringUtils.hasText(mailProperties.getFrom())
                ? mailProperties.getFrom().trim()
                : "no-reply@flowsuite.local");
        message.setTo(toEmail.trim());
        message.setSubject(template.subject());
        message.setText(template.body());

        try {
            mailSender.send(message);
            log.info("Email sent successfully recipientDomain={} subject='{}' dedupKey={}",
                    extractDomain(toEmail), template.subject(), deduplicationKey);
            return true;
        } catch (RuntimeException ex) {
            // Never let SMTP failures break core application transactions.
            log.error("Failed to send email recipientDomain={} subject='{}' dedupKey={} error={}",
                    extractDomain(toEmail), template.subject(), deduplicationKey, ex.getMessage());
            return false;
        }
    }

    public void clearDeduplicationCache() {
        recentDeliveries.clear();
    }

    private boolean claimDeduplicationSlot(String deduplicationKey) {
        Instant now = Instant.now();
        long windowSeconds = Math.max(1L, mailProperties.getDeduplicationWindowSeconds());
        recentDeliveries.entrySet().removeIf(entry -> entry.getValue().isBefore(now));
        Instant expiresAt = now.plusSeconds(windowSeconds);
        Instant previous = recentDeliveries.putIfAbsent(deduplicationKey, expiresAt);
        if (previous == null) {
            return true;
        }
        if (previous.isBefore(now)) {
            return recentDeliveries.replace(deduplicationKey, previous, expiresAt);
        }
        return false;
    }

    private String extractDomain(String email) {
        int atIndex = email.indexOf('@');
        return atIndex >= 0 && atIndex < email.length() - 1
                ? email.substring(atIndex + 1).trim()
                : "unknown";
    }
}
