package com.leanhduc.telegramclone.repository;

import com.leanhduc.telegramclone.model.Media;
import com.leanhduc.telegramclone.model.enums.MediaStatus;
import com.leanhduc.telegramclone.repository.projection.MediaUrlProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.Optional;

@Repository
public interface MediaRepository extends JpaRepository<Media, UUID> {
    List<Media> findByIdInAndOwnerId(List<UUID> ids, UUID ownerId);

    Optional<Media> findByStorageKey(String storageKey);

    List<Media> findByStatusAndUploadedAtBefore(MediaStatus status, OffsetDateTime threshold);

    List<Media> findByStatus(MediaStatus status);

    @Query("SELECT m.id AS id, m.url AS url FROM Media m WHERE m.id IN :ids")
    List<MediaUrlProjection> findUrlsByIdIn(@Param("ids") Collection<UUID> ids);
}
