package com.leanhduc.telegramclone.service.contact;

import com.leanhduc.telegramclone.dto.contact.AddContactRequest;
import com.leanhduc.telegramclone.dto.contact.ContactResponse;
import com.leanhduc.telegramclone.dto.contact.UpdateContactRequest;
import com.leanhduc.telegramclone.dto.notification.ConversationMuteResponse;
import com.leanhduc.telegramclone.event.ConversationMuteUpdatedEvent;
import com.leanhduc.telegramclone.exception.BusinessException;
import com.leanhduc.telegramclone.exception.ErrorCode;
import com.leanhduc.telegramclone.mapper.ContactMapper;
import com.leanhduc.telegramclone.model.Contact;
import com.leanhduc.telegramclone.model.ContactId;
import com.leanhduc.telegramclone.model.ConversationMember;
import com.leanhduc.telegramclone.model.User;
import com.leanhduc.telegramclone.repository.ContactRepository;
import com.leanhduc.telegramclone.repository.ConversationMemberRepository;
import com.leanhduc.telegramclone.repository.ConversationRepository;
import com.leanhduc.telegramclone.repository.UserRepository;
import com.leanhduc.telegramclone.service.Presence.IPresenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import com.leanhduc.telegramclone.repository.MediaRepository;
import com.leanhduc.telegramclone.model.Media;

@Service
@RequiredArgsConstructor
public class ContactService implements IContactService {
    private final ContactRepository contactRepository;
    private final UserRepository userRepository;
    private final ContactMapper contactMapper;
    private final IPresenceService presenceService;
    private final MediaRepository mediaRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final ApplicationEventPublisher eventPublisher;

    private String resolveAvatarUrl(UUID avatarMediaId) {
        if (avatarMediaId == null) return null;
        return mediaRepository.findById(avatarMediaId)
                .map(Media::getUrl)
                .orElse(null);
    }

    @Override
    public void addContact(UUID ownerId, AddContactRequest request) {
        if (ownerId.equals(request.contactId())) {
            throw new BusinessException(ErrorCode.CANNOT_ADD_SELF);
        }

        ContactId contactId = new ContactId(ownerId, request.contactId());
        if (contactRepository.existsById(contactId)) {
            throw new BusinessException(ErrorCode.CONTACT_ALREADY_EXISTS);
        }
        User owner = userRepository.getReferenceById(ownerId);
        User friend = userRepository.findById(request.contactId())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        Contact newContact = Contact.builder()
                .id(contactId)
                .owner(owner)
                .contact(friend)
                .alias(request.alias())
                .build();

        contactRepository.save(newContact);
    }

    @Override
    public Page<ContactResponse> getContacts(UUID ownerId, Pageable pageable) {
        Page<Contact> contactPage = contactRepository.findByIdOwnerIdAndBlockedFalse(ownerId, pageable);
        return mapToContactResponsePage(contactPage);
    }

    @Override
    public Page<ContactResponse> getBlockedContacts(UUID ownerId, Pageable pageable) {
        Page<Contact> contactPage = contactRepository.findByIdOwnerIdAndBlockedTrue(ownerId, pageable);
        return mapToContactResponsePage(contactPage);
    }

    private Page<ContactResponse> mapToContactResponsePage(Page<Contact> contactPage) {
        return contactPage.map(contact -> {
            ContactResponse response = contactMapper.toResponse(contact);
            boolean online = presenceService.isUserOnline(contact.getContact().getId());
            String avatarUrl = resolveAvatarUrl(contact.getContact().getAvatarMediaId());
            return new ContactResponse(
                    response.contactId(),
                    response.userId(),
                    response.username(),
                    response.displayName(),
                    response.alias(),
                    response.addedAt(),
                    avatarUrl,
                    online,
                    response.lastSeen()
            );
        });
    }

    @Override
    public ContactResponse getContact(UUID ownerId, UUID contactId) {
        Contact contact = contactRepository.findByIdOwnerIdAndIdContactId(ownerId, contactId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        ContactResponse response = contactMapper.toResponse(contact);
        boolean online = presenceService.isUserOnline(contactId);
        String avatarUrl = resolveAvatarUrl(contact.getContact().getAvatarMediaId());
        return new ContactResponse(
                response.contactId(),
                response.userId(),
                response.username(),
                response.displayName(),
                response.alias(),
                response.addedAt(),
                avatarUrl,
                online,
                response.lastSeen()
        );
    }

    @Override
    @Transactional
    public void updateContactStatus(UUID ownerId, UUID contactId, UpdateContactRequest request) {
        Contact contact = contactRepository.findByIdOwnerIdAndIdContactId(ownerId, contactId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (request.alias() != null) {
            contact.setAlias(request.alias());
        }
        if (request.isMuted() != null) {
            boolean muted = Boolean.TRUE.equals(request.isMuted());
            contact.setMuted(muted);
            if (conversationRepository != null && memberRepository != null) {
                conversationRepository.findPrivateConversationByUsers(ownerId, contactId)
                        .ifPresent(conv -> memberRepository
                                .findByConversationIdAndUserIdAndLeftAtIsNull(conv.getId(), ownerId)
                                .ifPresent(member -> {
                                    Instant targetMutedUntil = muted ? ConversationMember.PERMANENT_MUTE_UNTIL : null;
                                    member.setMuted(muted);
                                    member.setMutedUntil(targetMutedUntil);
                                    memberRepository.save(member);
                                    if (eventPublisher != null) {
                                        eventPublisher.publishEvent(new ConversationMuteUpdatedEvent(
                                                ownerId,
                                                new ConversationMuteResponse(conv.getId(), muted, targetMutedUntil)
                                        ));
                                    }
                                }));
            }
        }
        if (request.isBlocked() != null) {
            contact.setBlocked(request.isBlocked());
        }
        contactRepository.save(contact);
    }

    @Override
    public void deleteContact(UUID ownerId, UUID contactId) {
         Contact contact = contactRepository.findByIdOwnerIdAndIdContactId(ownerId, contactId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        contactRepository.delete(contact);
    }
}
