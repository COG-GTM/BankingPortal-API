package com.webapp.bankingportal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import com.webapp.bankingportal.GreenMailJavaMailSender;

import jakarta.mail.BodyPart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import lombok.val;

// Covers EmailServiceImpl: HTML mail delivery over SMTP (GreenMail), failure reporting, attachments and templates.
class EmailServiceImplTests {

    private final EmailServiceImpl emailService = new EmailServiceImpl(new GreenMailJavaMailSender());

    private static String uniqueAddress() {
        return "user@" + UUID.randomUUID() + ".example.com";
    }

    static String htmlOf(Part part) throws Exception {
        if (part.isMimeType("text/html")) {
            return part.getContent().toString();
        }
        if (part.getContent() instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                val html = htmlOf(multipart.getBodyPart(i));
                if (html != null) {
                    return html;
                }
            }
        }
        return null;
    }

    @Test
    void sendEmail_deliversHtmlMessageToRecipient() throws Exception {
        val to = uniqueAddress();

        emailService.sendEmail(to, "Hello", "<p>Welcome aboard</p>").join();

        val messages = GreenMailJavaMailSender.getReceivedMessagesForDomain(to);
        assertThat(messages).hasSize(1);
        assertThat(messages[0].getSubject()).isEqualTo("Hello");
        assertThat(messages[0].getAllRecipients()[0].toString()).isEqualTo(to);
        assertThat(htmlOf(messages[0])).isEqualTo("<p>Welcome aboard</p>");
    }

    @Test
    void sendEmail_completesExceptionallyWhenSmtpIsUnreachable() {
        val unreachable = new JavaMailSenderImpl();
        unreachable.setHost("localhost");
        unreachable.setPort(1);
        val service = new EmailServiceImpl(unreachable);

        val future = service.sendEmail(uniqueAddress(), "Hello", "<p>x</p>");

        assertThat(future).isCompletedExceptionally();
        assertThatThrownBy(future::join).isInstanceOf(CompletionException.class).hasCauseInstanceOf(MailException.class);
    }

    @Test
    void sendEmailWithAttachment_deliversFileAsAttachment(@TempDir Path dir) throws Exception {
        val to = uniqueAddress();
        val file = Files.writeString(dir.resolve("statement.txt"), "Opening balance: 100.00");

        emailService.sendEmailWithAttachment(to, "Statement", "<p>See attached</p>", file.toString());

        val messages = GreenMailJavaMailSender.getReceivedMessagesForDomain(to);
        assertThat(messages).hasSize(1);
        val multipart = (MimeMultipart) messages[0].getContent();
        BodyPart attachment = null;
        for (int i = 0; i < multipart.getCount(); i++) {
            if (Part.ATTACHMENT.equalsIgnoreCase(multipart.getBodyPart(i).getDisposition())) {
                attachment = multipart.getBodyPart(i);
            }
        }
        assertThat(attachment).isNotNull();
        assertThat(attachment.getFileName()).isEqualTo("statement.txt");
        assertThat(new String(attachment.getInputStream().readAllBytes())).isEqualTo("Opening balance: 100.00");
        assertThat(htmlOf((MimeMessage) messages[0])).isEqualTo("<p>See attached</p>");
    }

    @Test
    void loginTemplate_includesNameTimeAndLocation() {
        val html = emailService.getLoginEmailTemplate("Jane Doe", "2026-01-01 10:00", "Lisbon, Portugal");

        assertThat(html).contains("Jane Doe").contains("2026-01-01 10:00").contains("Lisbon, Portugal");
    }

    @Test
    void otpTemplate_includesOtpAccountAndExpiry() {
        val html = emailService.getOtpLoginEmailTemplate("Jane Doe", "xxx456", "987654");

        assertThat(html).contains("Jane Doe").contains("xxx456").contains("987654")
                .contains(OtpServiceImpl.OTP_EXPIRY_MINUTES + " minutes");
    }

    @Test
    void bankStatementTemplate_wrapsStatementText() {
        val html = emailService.getBankStatementEmailTemplate("Jane Doe", "DEPOSIT 100.00");

        assertThat(html).contains("Dear Jane Doe").contains("<pre").contains("DEPOSIT 100.00");
    }
}
