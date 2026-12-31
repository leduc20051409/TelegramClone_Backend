package com.leanhduc.telegramclone.dto.notification;

import com.leanhduc.telegramclone.model.enums.PushPlatform;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterPushTokenRequest(
        @NotBlank(message = "Push token must not be blank")
        @Size(max = 512, message = "Push token is too long")
        String token,

        @NotNull(message = "Platform is required")
        PushPlatform platform,

        @Size(max = 255, message = "Device info must not exceed 255 characters")
        String deviceInfo
) {
}
