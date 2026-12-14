package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.RenthubApplication;
import com.bohakka.renthub.dto.EmailContent;
import com.bohakka.renthub.dto.EmailContent.Action;
import com.bohakka.renthub.dto.EmailContent.Detail;
import com.bohakka.renthub.dto.EmailMessage;
import com.bohakka.renthub.service.MailComposer;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;

/** Resolves the texts of an e-mail into {@link EmailContent} and has it rendered as HTML and as plain text. */
@Service
@RequiredArgsConstructor
public class MailComposerImpl implements MailComposer {

	private final MessageSource messages;
	private final MailHtmlRenderer htmlRenderer;
	private final MailTextRenderer textRenderer;

	@Override
	public EmailMessage compose(String to, String keyPrefix, String actionUrl, Object... args) {
		EmailContent content = new EmailContent(
			text(keyPrefix + ".title", args),
			text("mail.layout.greeting", args),
			List.of(text(keyPrefix + ".text", args).split("\n\n")),
			details(keyPrefix, args),
			optionalText(keyPrefix + ".quote", args),
			new Action(text(keyPrefix + ".action", args), actionUrl, text("mail.layout.link-hint", args)),
			optionalText(keyPrefix + ".note", args),
			text("mail.layout.signature", args),
			text("mail.layout.footer", args));
		return new EmailMessage(to, text(keyPrefix + ".subject", args), textRenderer.render(content),
			htmlRenderer.render(content));
	}

	private List<Detail> details(String keyPrefix, Object[] args) {
		String names = optionalText(keyPrefix + ".details", args);
		if (names == null) {
			return List.of();
		}
		return Arrays.stream(names.split(","))
			.map(name -> "mail.detail." + name.strip())
			.map(key -> new Detail(text(key + ".label", args), text(key + ".value", args)))
			.toList();
	}

	private String text(String key, Object[] args) {
		return messages.getMessage(key, args, RenthubApplication.UI_LOCALE);
	}

	private String optionalText(String key, Object[] args) {
		return messages.getMessage(key, args, null, RenthubApplication.UI_LOCALE);
	}
}
