package com.leanhduc.telegramclone.mapper;

import com.leanhduc.telegramclone.dto.auth.RefreshTokenResponse;
import com.leanhduc.telegramclone.model.RefreshToken;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper (componentModel = "spring")
public interface RefreshTokenMapper {

    @Mapping(source = "rawToken", target = "token")
    @Mapping(source = "entity.expiresAt", target = "expiresAt")
    @Mapping(source = "entity.user.id", target = "userId")
    @Mapping(source = "entity.user.email", target = "email")
    @Mapping(source = "entity.user.role", target = "role")
    RefreshTokenResponse toResponse(RefreshToken entity, String rawToken);

    @Mapping(source = "token", target = "token")
    @Mapping(source = "expiresAt", target = "expiresAt")
    @Mapping(source = "user.id", target = "userId")
    @Mapping(source = "user.email", target = "email")
    @Mapping(source = "user.role", target = "role")
    RefreshTokenResponse toResponse(RefreshToken entity);
}
