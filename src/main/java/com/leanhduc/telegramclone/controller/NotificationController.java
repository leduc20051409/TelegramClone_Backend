package com.leanhduc.telegramclone.controller;

import com.leanhduc.telegramclone.dto.notification.NotificationSettingsDto;
import com.leanhduc.telegramclone.dto.notification.RegisterPushTokenRequest;
import com.leanhduc.telegramclone.dto.notification.UnregisterPushTokenRequest;
import com.leanhduc.telegramclone.dto.notification.UpdateNotificationSettingsRequest;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.service.notification.INotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class NotificationController {

    private final INotificationService notificationService;

    @GetMapping("/api/users/me/notification-settings")
    public ResponseEntity<NotificationSettingsDto> getSettings(Principal principal) {
        UUID userId = UUID.fromString(principal.getName());
        return ResponseEntity.ok(notificationService.getSettings(userId));
    }

    @PutMapping("/api/users/me/notification-settings")
    public ResponseEntity<NotificationSettingsDto> updateSettings(
            @RequestBody UpdateNotificationSettingsRequest request,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        return ResponseEntity.ok(notificationService.updateSettings(userId, request));
    }

    @PostMapping("/api/push/tokens")
    public ResponseEntity<Void> registerPushToken(
            @Valid @RequestBody RegisterPushTokenRequest request,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        notificationService.registerPushToken(userId, request);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/api/push/tokens")
    public ResponseEntity<Void> unregisterPushToken(
            @RequestParam(required = false) String token,
            @RequestBody(required = false) UnregisterPushTokenRequest request,
            Principal principal
    ) {
        UUID userId = UUID.fromString(principal.getName());
        String effectiveToken = request != null && request.token() != null ? request.token() : token;
        if (effectiveToken == null || effectiveToken.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PUSH_TOKEN);
        }
        notificationService.unregisterPushToken(userId, effectiveToken);
        return ResponseEntity.noContent().build();
    }
}
