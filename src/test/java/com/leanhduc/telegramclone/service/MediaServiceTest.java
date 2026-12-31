package com.leanhduc.telegramclone.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import com.leanhduc.telegramclone.dto.media.UploadResponseDto;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.model.Media;
import com.leanhduc.telegramclone.repository.ConversationMemberRepository;
import com.leanhduc.telegramclone.repository.ConversationRepository;
import com.leanhduc.telegramclone.repository.MediaRepository;
import com.leanhduc.telegramclone.service.conversation.IPermissionService;
import com.leanhduc.telegramclone.service.media.MediaService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MediaServiceTest {

    @Mock
    private Cloudinary cloudinary;
    @Mock
    private Uploader uploader;
    @Mock
    private MediaRepository mediaRepository;
    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ConversationMemberRepository conversationMemberRepository;
    @Mock
    private IPermissionService permissionService;

    @InjectMocks
    private MediaService mediaService;

    private static byte[] createFtypHeaderPayload(int size) {
        byte[] data = new byte[size];
        data[0] = 0x00;
        data[1] = 0x00;
        data[2] = 0x00;
        data[3] = 0x18;
        data[4] = 'f';
        data[5] = 't';
        data[6] = 'y';
        data[7] = 'p';
        data[8] = 'i';
        data[9] = 's';
        data[10] = 'o';
        data[11] = 'm';
        return data;
    }

    private static byte[] createPngPayload() {
        byte[] data = new byte[128];
        data[0] = (byte) 0x89;
        data[1] = 'P';
        data[2] = 'N';
        data[3] = 'G';
        data[4] = 0x0D;
        data[5] = 0x0A;
        data[6] = 0x1A;
        data[7] = 0x0A;
        return data;
    }

    @Test
    @DisplayName("Should upload video (.mov) via temp File with resource_type=video and clean up temp file")
    @SuppressWarnings("unchecked")
    void uploadFile_videoMov_shouldSucceedWithUniquePublicId() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile videoFile = new MockMultipartFile(
                "file", "clip.mov", "video/quicktime", createFtypHeaderPayload(1024)
        );

        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(File.class), anyMap())).thenReturn(Map.of(
                "secure_url", "https://res.cloudinary.com/demo/video/upload/clip.mov",
                "public_id", "telegram-clone/" + userId + "/uuid_clip",
                "width", 1920,
                "height", 1080,
                "duration", 12.5
        ));
        when(mediaRepository.save(any(Media.class))).thenAnswer(inv -> {
            Media m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            return m;
        });

        UploadResponseDto dto = mediaService.uploadFile(userId, videoFile);

        assertNotNull(dto.mediaId());
        assertEquals("video/quicktime", dto.fileType());

        ArgumentCaptor<File> fileCaptor = ArgumentCaptor.forClass(File.class);
        ArgumentCaptor<Map<String, Object>> optionsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(uploader).upload(fileCaptor.capture(), optionsCaptor.capture());

        assertFalse(fileCaptor.getValue().exists(), "Temporary upload file must be deleted after upload");
        Map<String, Object> options = optionsCaptor.getValue();
        assertEquals("video", options.get("resource_type"));
        String publicId = (String) options.get("public_id");
        assertNotNull(publicId);
        assertTrue(publicId.endsWith("_clip"));
        assertNotEquals("clip", publicId);
    }

    @Test
    @DisplayName("Should upload video with asFile=true using resource_type=raw and preserving extension")
    @SuppressWarnings("unchecked")
    void uploadFile_videoAsFile_shouldUseRawResourceTypeAndKeepExtension() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile videoFile = new MockMultipartFile(
                "file", "clip.mp4", "video/mp4", createFtypHeaderPayload(1024)
        );

        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(File.class), anyMap())).thenReturn(Map.of(
                "secure_url", "https://res.cloudinary.com/demo/raw/upload/uuid_clip.mp4",
                "public_id", "telegram-clone/" + userId + "/uuid_clip.mp4"
        ));
        when(mediaRepository.save(any(Media.class))).thenAnswer(inv -> {
            Media m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            return m;
        });

        UploadResponseDto dto = mediaService.uploadFile(userId, videoFile, true);

        assertNotNull(dto.mediaId());
        ArgumentCaptor<File> fileCaptor = ArgumentCaptor.forClass(File.class);
        ArgumentCaptor<Map<String, Object>> optionsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(uploader).upload(fileCaptor.capture(), optionsCaptor.capture());
        assertFalse(fileCaptor.getValue().exists(), "Temporary upload file must be deleted after upload");
        Map<String, Object> options = optionsCaptor.getValue();
        assertEquals("raw", options.get("resource_type"));
        String publicId = (String) options.get("public_id");
        assertNotNull(publicId);
        assertTrue(publicId.endsWith("_clip.mp4"));
    }

    @Test
    @DisplayName("Should reject image larger than 10 MB with FILE_SIZE_EXCEEDED")
    void uploadFile_imageOver10Mb_shouldThrow() {
        UUID userId = UUID.randomUUID();
        MockMultipartFile largeImage = new MockMultipartFile(
                "file", "big.png", "image/png", new byte[(10 * 1024 * 1024) + 1]
        );

        BusinessException ex = assertThrows(BusinessException.class,
                () -> mediaService.uploadFile(userId, largeImage));
        assertEquals(ErrorCode.FILE_SIZE_EXCEEDED, ex.getErrorCode());
    }

    @Test
    @DisplayName("Should allow 15 MB video (under 50 MB limit)")
    void uploadFile_video15Mb_shouldPassSizeCheck() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile video = new MockMultipartFile(
                "file", "demo.mp4", "video/mp4", createFtypHeaderPayload(15 * 1024 * 1024)
        );

        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(File.class), anyMap())).thenReturn(Map.of(
                "secure_url", "https://res.cloudinary.com/demo/video/upload/demo.mp4",
                "public_id", "telegram-clone/" + userId + "/uuid_demo"
        ));
        when(mediaRepository.save(any(Media.class))).thenAnswer(inv -> {
            Media m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            return m;
        });

        UploadResponseDto dto = mediaService.uploadFile(userId, video);
        assertNotNull(dto.mediaId());
        ArgumentCaptor<File> fileCaptor = ArgumentCaptor.forClass(File.class);
        verify(uploader).upload(fileCaptor.capture(), anyMap());
        assertFalse(fileCaptor.getValue().exists());
    }

    @Test
    @DisplayName("Should reject spoofed file whose magic bytes do not match declared MIME type")
    void uploadFile_spoofedMagicBytes_shouldThrowUnsupportedFileType() {
        UUID userId = UUID.randomUUID();
        MockMultipartFile spoofedPng = new MockMultipartFile(
                "file", "fake.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)
        );

        BusinessException ex = assertThrows(BusinessException.class,
                () -> mediaService.uploadFile(userId, spoofedPng));
        assertEquals(ErrorCode.UNSUPPORTED_FILE_TYPE, ex.getErrorCode());
        verifyNoInteractions(cloudinary);
    }

    @Test
    @DisplayName("Should reject avatar with spoofed image MIME/magic bytes and clean up temp file on upload IOException")
    void uploadAvatar_spoofedOrFailure_handlesSafely() throws Exception {
        UUID userId = UUID.randomUUID();
        MockMultipartFile spoofedAvatar = new MockMultipartFile(
                "file", "avatar.png", "image/png", "not-a-png".getBytes(StandardCharsets.UTF_8)
        );
        BusinessException spoofEx = assertThrows(BusinessException.class,
                () -> mediaService.uploadAvatar(userId, spoofedAvatar, "USER", null));
        assertEquals(ErrorCode.UNSUPPORTED_FILE_TYPE, spoofEx.getErrorCode());

        MockMultipartFile validAvatar = new MockMultipartFile(
                "file", "avatar.png", "image/png", createPngPayload()
        );
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.upload(any(File.class), anyMap())).thenThrow(new IOException("upload failed"));

        BusinessException ioEx = assertThrows(BusinessException.class,
                () -> mediaService.uploadAvatar(userId, validAvatar, "USER", null));
        assertEquals(ErrorCode.FILE_UPLOAD_FAILED, ioEx.getErrorCode());

        ArgumentCaptor<File> fileCaptor = ArgumentCaptor.forClass(File.class);
        verify(uploader).upload(fileCaptor.capture(), anyMap());
        assertFalse(fileCaptor.getValue().exists(), "Temporary avatar file must be deleted on failure");
    }

    @Test
    @DisplayName("destroyOnCloudinary should return true for ok/not found and false on IOException")
    void destroyOnCloudinary_handlesOkNotFoundAndErrors() throws Exception {
        when(cloudinary.uploader()).thenReturn(uploader);
        when(uploader.destroy(eq("key1"), anyMap())).thenReturn(Map.of("result", "ok"));
        when(uploader.destroy(eq("key2"), anyMap())).thenReturn(Map.of("result", "not found"));
        when(uploader.destroy(eq("key3"), anyMap())).thenThrow(new IOException("network error"));

        assertTrue(mediaService.destroyOnCloudinary("key1", "video"));
        assertTrue(mediaService.destroyOnCloudinary("key2", "video"));
        assertFalse(mediaService.destroyOnCloudinary("key3", "video"));
    }
}
