package com.bohakka.renthub.service;

import com.bohakka.renthub.event.ChatUnreadNotice;
import com.bohakka.renthub.properties.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * E-mails a participant about unread chat messages (D-57) after the job's transaction commits, on the async pool.
 * Texts are {@code mail.chat.unread.*}: {0} recipient, {1} sender, {2} unread count; the button opens the conversation.
 */
@Component
@RequiredArgsConstructor
public class ChatMailListener {

	private final MailDelivery delivery;
	private final MailComposer composer;
	private final AppProperties app;

	@Async
	@TransactionalEventListener
	public void onUnread(ChatUnreadNotice notice) {
		delivery.deliver(composer.compose(notice.recipientEmail(), "mail.chat.unread",
			app.baseUrl() + "/messages/" + notice.conversationId(), notice.recipientName(), notice.senderName(),
			String.valueOf(notice.unreadCount())), "chat " + notice.conversationId() + " unread");
	}
}
