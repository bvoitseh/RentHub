package com.bohakka.renthub.controller;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.http.MediaType;
import com.bohakka.renthub.entity.User;
import com.bohakka.renthub.service.AvatarService;
import com.bohakka.renthub.dto.GeoConsentRequest;
import com.bohakka.renthub.dto.OnlineStatusRequest;
import com.bohakka.renthub.dto.PasswordConfirmRequest;
import com.bohakka.renthub.dto.ProfileUpdateRequest;
import com.bohakka.renthub.dto.UserResponse;
import com.bohakka.renthub.security.AppUserDetails;
import com.bohakka.renthub.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** /api/v1/users/me — profile, geolocation consent, online-status visibility (D-58), profile photo (D-59), deactivation. */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
class MeController {

	private final AccountService accounts;
	private final AvatarService avatars;

	@PutMapping
	UserResponse updateProfile(@AuthenticationPrincipal AppUserDetails principal,
			@Valid @RequestBody ProfileUpdateRequest request) {
		return toResponse(accounts.updateProfile(principal.getId(), request));
	}

	@PutMapping("/geo-consent")
	UserResponse setGeoConsent(@AuthenticationPrincipal AppUserDetails principal,
			@Valid @RequestBody GeoConsentRequest request) {
		return toResponse(accounts.setGeoConsent(principal.getId(), request.consent()));
	}

	@PutMapping("/online-status")
	UserResponse setShowOnlineStatus(@AuthenticationPrincipal AppUserDetails principal,
			@Valid @RequestBody OnlineStatusRequest request) {
		return toResponse(accounts.setShowOnlineStatus(principal.getId(), request.visible()));
	}

	/** D-59: multipart field "file"; the browser sends a 512×512 square. */
	@PutMapping(path = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	UserResponse uploadAvatar(@AuthenticationPrincipal AppUserDetails principal, @RequestPart("file") MultipartFile file) {
		return toResponse(avatars.upload(principal.getId(), file));
	}

	@DeleteMapping("/avatar")
	UserResponse removeAvatar(@AuthenticationPrincipal AppUserDetails principal) {
		return toResponse(avatars.remove(principal.getId()));
	}

	@PostMapping("/deactivate")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deactivate(@AuthenticationPrincipal AppUserDetails principal, @Valid @RequestBody PasswordConfirmRequest request,
			HttpServletRequest http) {
		accounts.deactivate(principal.getId(), request.password(), http);
	}

	private UserResponse toResponse(User user) {
		return UserResponse.from(user, avatars.url(user));
	}
}
