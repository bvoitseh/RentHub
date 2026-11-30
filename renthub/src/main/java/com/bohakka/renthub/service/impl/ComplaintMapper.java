package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.service.AvatarService;
import com.bohakka.renthub.dto.ComplaintResponse;
import com.bohakka.renthub.entity.Complaint;
import com.bohakka.renthub.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Complaint → API record, inside the service transaction. */
@Component
@RequiredArgsConstructor
public class ComplaintMapper {

	private final AvatarService avatars;

	public ComplaintResponse toResponse(Complaint c) {
		return new ComplaintResponse(c.getId(), person(c.getAuthor()), person(c.getAgainstUser()),
			c.getBooking() == null ? null : c.getBooking().getId(),
			c.getEquipment() == null ? null : new ComplaintResponse.Item(c.getEquipment().getId(), c.getEquipment().getTitle()),
			c.getDescription(), c.getStatus(), c.getCreatedAt(), c.getDecidedAt());
	}

	private ComplaintResponse.Person person(User user) {
		return new ComplaintResponse.Person(user.getId(), user.getName(), avatars.url(user));
	}
}
