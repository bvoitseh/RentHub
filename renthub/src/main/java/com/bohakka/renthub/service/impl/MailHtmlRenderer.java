package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.dto.EmailContent;
import com.bohakka.renthub.dto.EmailContent.Action;
import com.bohakka.renthub.dto.EmailContent.Detail;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * HTML version of an e-mail: the page is templates/mail/layout.html, the optional blocks are the fragments below.
 * Styles are inline and the layout uses tables because mail clients drop or ignore most other CSS; there are no images,
 * which many clients block. Every text is escaped here: names, listing titles, reasons and reviews are user input.
 */
@Component
class MailHtmlRenderer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)}}");

	private static final String PARAGRAPH = """
		<p style="margin:0 0 16px;">{{text}}</p>
		""";
	private static final String DETAILS = """
		<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" bgcolor="#f8fafc" \
		style="margin:0 0 16px;background-color:#f8fafc;border-radius:8px;">
		{{rows}}</table>
		""";
	private static final String DETAIL_ROW = """
		<tr>
		<td valign="top" width="35%" style="padding:8px 8px 8px 16px;color:#64748b;font-size:14px;">{{label}}</td>
		<td valign="top" style="padding:8px 16px 8px 8px;color:#0f172a;font-size:15px;font-weight:600;">{{value}}</td>
		</tr>
		""";
	private static final String QUOTE = """
		<blockquote style="margin:0 0 16px;padding:12px 16px;border-left:4px solid #14b8a6;background-color:#f0fdfa;\
		color:#0f172a;">{{text}}</blockquote>
		""";
	private static final String ACTION = """
		<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:24px 0 16px;">
		<tr><td align="center" bgcolor="#0f766e" style="border-radius:8px;background-color:#0f766e;">
		<a href="{{url}}" style="display:inline-block;padding:12px 24px;color:#ffffff;font-size:16px;font-weight:600;\
		text-decoration:none;">{{label}}</a>
		</td></tr></table>
		<p style="margin:0 0 16px;color:#64748b;font-size:13px;">{{hint}}<br>
		<a href="{{url}}" style="color:#0f766e;word-break:break-all;">{{url}}</a></p>
		""";
	private static final String NOTE = """
		<p style="margin:0 0 16px;color:#64748b;font-size:14px;">{{text}}</p>
		""";

	private final String layout;

	MailHtmlRenderer(@Value("classpath:templates/mail/layout.html") Resource layout) throws IOException {
		this.layout = layout.getContentAsString(StandardCharsets.UTF_8);
	}

	String render(EmailContent content) {
		return fill(layout, Map.of(
			"title", escape(content.title()),
			"preheader", escape(content.paragraphs().getFirst()),
			"content", content(content),
			"signature", escape(content.signature()),
			"footer", escape(content.footer())));
	}

	private static String content(EmailContent content) {
		StringBuilder html = new StringBuilder(text(PARAGRAPH, content.greeting()));
		content.paragraphs().forEach(paragraph -> html.append(text(PARAGRAPH, paragraph)));
		if (!content.details().isEmpty()) {
			html.append(fill(DETAILS, Map.of("rows", rows(content.details()))));
		}
		if (content.quote() != null) {
			html.append(text(QUOTE, content.quote()));
		}
		html.append(action(content.action()));
		if (content.note() != null) {
			html.append(text(NOTE, content.note()));
		}
		return html.toString();
	}

	private static String rows(List<Detail> details) {
		return details.stream()
			.map(detail -> fill(DETAIL_ROW, Map.of("label", escape(detail.label()), "value", escape(detail.value()))))
			.collect(Collectors.joining());
	}

	private static String action(Action action) {
		return fill(ACTION, Map.of("url", escape(action.url()), "label", escape(action.label()),
			"hint", escape(action.hint())));
	}

	private static String text(String fragment, String text) {
		return fill(fragment, Map.of("text", escape(text)));
	}

	private static String escape(String text) {
		return HtmlUtils.htmlEscape(text, StandardCharsets.UTF_8.name()).replace("\n", "<br>");
	}

	/** One pass over the template, so a "{{…}}" typed by a user inside a value is never treated as a placeholder. */
	private static String fill(String template, Map<String, String> values) {
		return PLACEHOLDER.matcher(template)
			.replaceAll(match -> Matcher.quoteReplacement(values.get(match.group(1))));
	}
}
