package com.bohakka.renthub.service.impl;

import com.bohakka.renthub.entity.User;
import com.bohakka.renthub.event.StoredObjectUploaded;
import com.bohakka.renthub.event.StoredObjectsRemoved;
import com.bohakka.renthub.exception.BusinessRuleException;
import com.bohakka.renthub.exception.NotFoundException;
import com.bohakka.renthub.repository.UserRepository;
import com.bohakka.renthub.service.AvatarService;
import com.bohakka.renthub.service.ObjectStorage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

/**
 * {@link AvatarService} (D-59). The browser already crops the photo to a 512×512 square; the server still checks the
 * size (≤ 2 MB) and the leading bytes ({@link ImageFormat}). Photos are public like listing photos, under
 * {@code avatars/{user}/{uuid}.{ext}}; a replaced or removed file is deleted after the commit, and a fresh upload is
 * deleted again if the transaction rolls back (the existing storage clean-up events).
 */
@Service
@RequiredArgsConstructor
public class AvatarServiceImpl implements AvatarService {

	public static final int MAX_MEGABYTES = 2;
	private static final long MAX_BYTES = DataSize.ofMegabytes(MAX_MEGABYTES).toBytes();

	private final UserRepository users;
	private final ObjectStorage storage;
	private final ApplicationEventPublisher events;

	@Override
	@Transactional
	public User upload(Long userId, MultipartFile file) {
		User user = find(userId);
		if (file == null || file.isEmpty()) {
			throw new BusinessRuleException("photo.empty", "photo.empty");
		}
		if (file.getSize() > MAX_BYTES) {
			throw new BusinessRuleException("avatar.too_large", "photo.too_large", MAX_MEGABYTES);
		}
		byte[] content;
		try {
			content = file.getBytes();
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		ImageFormat format = ImageFormat.detect(content)
			.orElseThrow(() -> new BusinessRuleException("photo.unsupported_type", "photo.unsupported_type"));
		String key = "avatars/%d/%s.%s".formatted(user.getId(), UUID.randomUUID(), format.extension());
		storage.put(key, content, format.contentType());
		events.publishEvent(new StoredObjectUploaded(key));
		removeLater(user.replaceAvatar(key));
		return user;
	}

	@Override
	@Transactional
	public User remove(Long userId) {
		User user = find(userId);
		removeLater(user.removeAvatar());
		return user;
	}

	@Override
	public String url(User user) {
		return user.getAvatarKey() == null ? null : storage.publicUrl(user.getAvatarKey());
	}

	private void removeLater(String previousKey) {
		if (previousKey != null) {
			events.publishEvent(new StoredObjectsRemoved(List.of(previousKey)));
		}
	}

	private User find(Long userId) {
		return users.findById(userId).orElseThrow(() -> new NotFoundException("user.not_found", "user.not_found"));
	}
}
