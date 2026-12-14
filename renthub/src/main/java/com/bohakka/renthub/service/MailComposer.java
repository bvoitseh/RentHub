package com.bohakka.renthub.service;

import com.bohakka.renthub.dto.EmailMessage;

/** Builds the branded HTML e-mail and its plain-text version from the texts in messages_uk.properties (D-67). */
public interface MailComposer {

	/**
	 * @param keyPrefix e.g. {@code mail.verify}; the keys {@code .subject}, {@code .title}, {@code .text} (paragraphs
	 *                  separated by a blank line) and {@code .action} (button label) are required, {@code .details}
	 *                  (comma-separated {@code mail.detail.*} names), {@code .quote} and {@code .note} are optional
	 * @param actionUrl absolute link behind the button
	 * @param args      MessageFormat arguments shared by all texts of the e-mail; {0} is always the recipient's name
	 */
	EmailMessage compose(String to, String keyPrefix, String actionUrl, Object... args);
}
