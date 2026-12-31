package com.leanhduc.telegramclone.dto.notification;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UnregisterPushTokenRequest(
        @NotBlank(message = "Push token must not be blank")
        @Size(max = 512, message = "Push token is too long")
        String token
) {
}
