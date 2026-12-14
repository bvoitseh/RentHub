package com.bohakka.renthub.dto;

/** An e-mail to one recipient in two equivalent versions, HTML and plain text (D-68); all texts are Ukrainian. */
public record EmailMessage(String to, String subject, String text, String html) {
}
