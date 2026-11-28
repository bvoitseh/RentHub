-- User avatars (D-59): the key of the optional profile photo in the public photos bucket (avatars/{user}/{uuid}.ext);
-- NULL = no photo, the UI then shows the initials.
ALTER TABLE users ADD COLUMN avatar_key VARCHAR(255);
