package com.leanhduc.telegramclone.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_notification_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserNotificationSettings {

    @Id
    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "private_enabled", nullable = false)
    @Builder.Default
    private boolean privateEnabled = true;

    @Column(name = "group_enabled", nullable = false)
    @Builder.Default
    private boolean groupEnabled = true;

    @Column(name = "channel_enabled", nullable = false)
    @Builder.Default
    private boolean channelEnabled = true;

    @Column(name = "sound_enabled", nullable = false)
    @Builder.Default
    private boolean soundEnabled = true;

    @Column(name = "preview_enabled", nullable = false)
    @Builder.Default
    private boolean previewEnabled = true;

    @Column(name = "desktop_enabled", nullable = false)
    @Builder.Default
    private boolean desktopEnabled = true;

    @Column(name = "mute_mention_override", nullable = false)
    @Builder.Default
    private boolean muteMentionOverride = true;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
