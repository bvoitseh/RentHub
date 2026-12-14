package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.dto.EmailMessage;
import com.bohakka.renthub.service.MailGateway;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.mail.autoconfigure.MailProperties;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP implementation; the relay is configured by the SMTP_* variables (Gmail by default), sender = SMTP user, shown as
 * "RentHub". Messages are multipart: the client picks the HTML or the plain-text version.
 */
@Component
@RequiredArgsConstructor
public class SmtpMailGateway implements MailGateway {

	private static final String SENDER_NAME = "RentHub";

	private final JavaMailSender mailSender;
	private final MailProperties mailProperties;

	@Override
	public void send(EmailMessage message) {
		mailSender.send(mimeMessage -> {
			MimeMessageHelper mail = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
			mail.setFrom(mailProperties.getUsername(), SENDER_NAME);
			mail.setTo(message.to());
			mail.setSubject(message.subject());
			mail.setText(message.text(), message.html());
		});
	}
}
