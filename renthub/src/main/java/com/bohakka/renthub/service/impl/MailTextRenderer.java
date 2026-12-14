package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.dto.EmailContent;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Plain-text version of an e-mail, for clients that do not show HTML. */
@Component
class MailTextRenderer {

	String render(EmailContent content) {
		List<String> blocks = new ArrayList<>();
		blocks.add(content.greeting());
		blocks.addAll(content.paragraphs());
		if (!content.details().isEmpty()) {
			blocks.add(content.details().stream()
				.map(detail -> detail.label() + ": " + detail.value())
				.collect(Collectors.joining("\n")));
		}
		if (content.quote() != null) {
			blocks.add("«" + content.quote() + "»");
		}
		blocks.add(content.action().label() + ":\n" + content.action().url());
		if (content.note() != null) {
			blocks.add(content.note());
		}
		blocks.add(content.signature());
		return String.join("\n\n", blocks);
	}
}
