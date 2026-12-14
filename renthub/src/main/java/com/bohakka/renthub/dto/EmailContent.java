package com.bohakka.renthub.dto;

import java.util.List;

/**
 * The parts of an e-mail before rendering (D-68), already in Ukrainian but not escaped. {@code details} may be empty;
 * {@code quote} (a cancellation reason, a review) and {@code note} (small print) may be null.
 */
public record EmailContent(String title, String greeting, List<String> paragraphs, List<Detail> details, String quote,
		Action action, String note, String signature, String footer) {

	/** One labelled fact, e.g. «Період» — «3 червня 2027». */
	public record Detail(String label, String value) {
	}

	/** The main link, shown as a button; {@code hint} introduces the same link as text in case the button fails. */
	public record Action(String label, String url, String hint) {
	}
}
