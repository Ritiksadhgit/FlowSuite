package com.flowsuite.service;

import com.flowsuite.config.MailProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Mock
    private JavaMailSender mailSender;

    private MailProperties mailProperties;
    private EmailService emailService;
    private EmailTemplateService templateService;

    @BeforeEach
    void setUp() {
        mailProperties = new MailProperties();
        mailProperties.setEnabled(true);
        mailProperties.setFrom("no-reply@flowsuite.test");
        mailProperties.setFrontendBaseUrl("https://app.flowsuite.test");
        mailProperties.setDeduplicationWindowSeconds(60L);

        emailService = new EmailService(mailSenderProvider, mailProperties);
        templateService = new EmailTemplateService(mailProperties);
    }

    @Test
    void sendEmailSyncSendsFormattedMessageViaJavaMailSender() {
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        EmailTemplateService.RenderedEmail rendered =
                templateService.welcomeEmail("Ritik Sadh", "Acme Corp");

        boolean sent = emailService.sendEmailSync("ritik@acme.com", rendered, "welcome:1:10");

        assertThat(sent).isTrue();
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());

        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getFrom()).isEqualTo("no-reply@flowsuite.test");
        assertThat(msg.getTo()).containsExactly("ritik@acme.com");
        assertThat(msg.getSubject()).contains("Welcome to FlowSuite");
        assertThat(msg.getText()).contains("Acme Corp").doesNotContain("password").doesNotContain("sk_test");
    }

    @Test
    void sendEmailSyncHandlesSmtpFailureGracefullyWithoutThrowing() {
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        doThrow(new MailSendException("SMTP connection refused"))
                .when(mailSender).send(any(SimpleMailMessage.class));

        EmailTemplateService.RenderedEmail rendered =
                templateService.passwordResetEmail("Ritik Sadh", "reset-tok-123");

        assertThatCode(() -> {
            boolean result = emailService.sendEmailSync("ritik@acme.com", rendered, null);
            assertThat(result).isFalse();
        }).doesNotThrowAnyException();
    }

    @Test
    void sendEmailSyncSuppressesDuplicateDeliveriesWithinDeduplicationWindow() {
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        EmailTemplateService.RenderedEmail rendered =
                templateService.billingNotificationEmail("Owner", "Acme Corp", "Payment succeeded", "Invoice paid");

        boolean first = emailService.sendEmailSync("owner@acme.com", rendered, "stripe:evt_dup:u:1");
        boolean second = emailService.sendEmailSync("owner@acme.com", rendered, "stripe:evt_dup:u:1");

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    void sendEmailSyncSkipsWhenDisabledOrMailSenderMissing() {
        mailProperties.setEnabled(false);
        EmailTemplateService.RenderedEmail rendered = templateService.projectUpdateEmail(
                "Alex", "Core Platform", "CORE", "Updated schedule", "ACTIVE"
        );
        assertThat(emailService.sendEmailSync("alex@acme.com", rendered, null)).isFalse();
        verify(mailSender, never()).send(any(SimpleMailMessage.class));

        mailProperties.setEnabled(true);
        when(mailSenderProvider.getIfAvailable()).thenReturn(null);
        assertThat(emailService.sendEmailSync("alex@acme.com", rendered, null)).isFalse();

        JavaMailSenderImpl blankHostSender = new JavaMailSenderImpl();
        blankHostSender.setHost("");
        when(mailSenderProvider.getIfAvailable()).thenReturn(blankHostSender);
        assertThat(emailService.sendEmailSync("alex@acme.com", rendered, null)).isFalse();
    }

    @Test
    void emailTemplatesRenderInvitationResetTaskProjectAndBillingMessagesCleanly() {
        var invite = templateService.teamInvitationEmail("Acme", "Owner", "MANAGER", "tok 1");
        assertThat(invite.subject()).contains("Acme");
        assertThat(invite.body()).contains("https://app.flowsuite.test/accept-invitation?token=tok+1");

        var task = templateService.taskAssignedEmail("Jane", "Setup DB", "CORE", "Core App", "HIGH", "2026-12-31");
        assertThat(task.subject()).contains("[CORE]").contains("Setup DB");
        assertThat(task.body()).contains("HIGH").contains("2026-12-31");
    }
}
