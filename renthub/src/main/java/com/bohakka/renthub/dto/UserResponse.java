package com.bohakka.renthub.dto;

import com.bohakka.renthub.entity.OwnerType;
import com.bohakka.renthub.entity.Role;
import com.bohakka.renthub.entity.User;

/** The caller's own account (GET /auth/me). The phone is the caller's own, so it may be shown (FR-3b). */
public record UserResponse(
		Long id,
		String name,
		String avatarUrl,
		String email,
		boolean emailVerified,
		String phone,
		Role role,
		String city,
		SettlementResponse settlement,
		boolean geoConsent,
		boolean showOnlineStatus,
		OwnerType ownerType,
		String companyName,
		String edrpou) {

	/** {@code avatarUrl} comes from {@code AvatarService.url(user)} (D-59). */
	public static UserResponse from(User user, String avatarUrl) {
		return new UserResponse(user.getId(), user.getName(), avatarUrl, user.getEmail(), user.isEmailVerified(), user.getPhone(),
			user.getRole(), user.getCity(), SettlementResponse.from(user.getSettlement()), user.isGeoConsent(), user.isShowOnlineStatus(),
			user.getOwnerType(), user.getCompanyName(),
			user.getEdrpou());
	}
}
