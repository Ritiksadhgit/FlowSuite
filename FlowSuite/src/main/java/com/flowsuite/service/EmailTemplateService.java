package com.flowsuite.service;

import com.flowsuite.config.MailProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class EmailTemplateService {

    private final MailProperties mailProperties;

    public RenderedEmail welcomeEmail(String fullName, String organizationName) {
        String safeName = fallback(fullName, "there");
        String safeOrg = fallback(organizationName, "your FlowSuite workspace");
        String subject = "Welcome to FlowSuite - " + safeOrg;
        String body = """
                Hi %s,

                Welcome to FlowSuite! Your workspace '%s' is ready.

                You can sign in here: %s/login

                Best regards,
                The FlowSuite Team
                """.formatted(safeName, safeOrg, baseUrl());
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail passwordResetEmail(String fullName, String rawResetToken) {
        String safeName = fallback(fullName, "there");
        String encodedToken = URLEncoder.encode(rawResetToken, StandardCharsets.UTF_8);
        String resetUrl = baseUrl() + "/reset-password?token=" + encodedToken;
        String subject = "FlowSuite Password Reset Instructions";
        String body = """
                Hi %s,

                We received a request to reset your FlowSuite password.
                Use the link below to choose a new password:

                %s

                If you did not request a password reset, you can safely ignore this email.

                Best regards,
                The FlowSuite Security Team
                """.formatted(safeName, resetUrl);
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail teamInvitationEmail(
            String organizationName,
            String inviterName,
            String roleName,
            String rawInviteToken
    ) {
        String safeOrg = fallback(organizationName, "a FlowSuite workspace");
        String safeInviter = fallback(inviterName, "A teammate");
        String encodedToken = URLEncoder.encode(rawInviteToken, StandardCharsets.UTF_8);
        String acceptUrl = baseUrl() + "/accept-invitation?token=" + encodedToken;
        String subject = "You're invited to join " + safeOrg + " on FlowSuite";
        String body = """
                Hello,

                %s has invited you to join '%s' on FlowSuite with the role %s.

                Accept your invitation using the link below:
                %s

                Best regards,
                The FlowSuite Team
                """.formatted(safeInviter, safeOrg, roleName, acceptUrl);
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail teamInvitationAcceptedEmail(
            String recipientName,
            String memberName,
            String memberEmail,
            String roleName,
            String organizationName
    ) {
        String subject = fallback(memberName, "A team member") + " joined " + fallback(organizationName, "your workspace");
        String body = """
                Hi %s,

                %s (%s) accepted their invitation and joined '%s' as %s.

                Best regards,
                The FlowSuite Team
                """.formatted(
                fallback(recipientName, "there"),
                fallback(memberName, "A new member"),
                fallback(memberEmail, ""),
                fallback(organizationName, "your workspace"),
                fallback(roleName, "MEMBER")
        );
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail taskAssignedEmail(
            String recipientName,
            String taskTitle,
            String projectCode,
            String projectName,
            String priority,
            String dueDate
    ) {
        String subject = "[" + fallback(projectCode, "TASK") + "] Task assigned: " + fallback(taskTitle, "Untitled Task");
        String body = """
                Hi %s,

                You have been assigned a task in project '%s' (%s):

                Task: %s
                Priority: %s
                Due Date: %s

                Sign in to view details: %s/projects

                Best regards,
                The FlowSuite Team
                """.formatted(
                fallback(recipientName, "there"),
                fallback(projectName, "Workspace Project"),
                fallback(projectCode, "-"),
                fallback(taskTitle, "Untitled Task"),
                fallback(priority, "MEDIUM"),
                fallback(dueDate, "Not set"),
                baseUrl()
        );
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail taskStatusUpdatedEmail(
            String recipientName,
            String taskTitle,
            String newStatus,
            String projectCode
    ) {
        String subject = "[" + fallback(projectCode, "TASK") + "] Status updated: " + fallback(taskTitle, "Task");
        String body = """
                Hi %s,

                The status of task '%s' (%s) was updated to %s.

                Sign in to review: %s/projects

                Best regards,
                The FlowSuite Team
                """.formatted(
                fallback(recipientName, "there"),
                fallback(taskTitle, "Task"),
                fallback(projectCode, "-"),
                fallback(newStatus, "UPDATED"),
                baseUrl()
        );
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail projectUpdateEmail(
            String recipientName,
            String projectName,
            String projectCode,
            String summary,
            String status
    ) {
        String subject = "Project update [" + fallback(projectCode, "PRJ") + "]: " + fallback(projectName, "Project");
        String body = """
                Hi %s,

                %s
                Project: %s (%s)
                Status: %s

                Sign in to view workspace projects: %s/projects

                Best regards,
                The FlowSuite Team
                """.formatted(
                fallback(recipientName, "there"),
                fallback(summary, "A project was updated in your workspace."),
                fallback(projectName, "Project"),
                fallback(projectCode, "-"),
                fallback(status, "ACTIVE"),
                baseUrl()
        );
        return new RenderedEmail(subject, body);
    }

    public RenderedEmail billingNotificationEmail(
            String recipientName,
            String organizationName,
            String title,
            String summary
    ) {
        String subject = "FlowSuite Billing - " + fallback(title, "Subscription Update");
        String body = """
                Hi %s,

                Billing update for workspace '%s':
                %s

                Manage your subscription anytime at: %s/billing

                Best regards,
                The FlowSuite Billing Team
                """.formatted(
                fallback(recipientName, "there"),
                fallback(organizationName, "your workspace"),
                fallback(summary, title),
                baseUrl()
        );
        return new RenderedEmail(subject, body);
    }

    private String baseUrl() {
        String configured = mailProperties.getFrontendBaseUrl();
        if (!StringUtils.hasText(configured)) {
            return "http://localhost:5173";
        }
        return configured.endsWith("/") ? configured.substring(0, configured.length() - 1) : configured.trim();
    }

    private String fallback(String value, String defaultValue) {
        return StringUtils.hasText(value) ? value.trim() : defaultValue;
    }

    public record RenderedEmail(String subject, String body) {
    }
}
