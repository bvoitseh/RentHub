package com.bohakka.renthub.service;

import com.bohakka.renthub.entity.User;
import org.springframework.web.multipart.MultipartFile;

/** Profile photos (D-59): upload, removal, and the public URL every user DTO carries. */
public interface AvatarService {

	/** Replaces the user's photo (JPEG/PNG/WebP up to 2 MB, checked by content); the old file is removed after commit. */
	User upload(Long userId, MultipartFile file);

	/** Removes the user's photo, if any; the UI falls back to the initials. */
	User remove(Long userId);

	/** The photo's public URL, or null when the user has none. */
	String url(User user);
}
