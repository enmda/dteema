package com.dteema.dteema.service;

import com.dteema.dteema.dto.chat.ChatSessionResponse;
import com.dteema.dteema.dto.chat.CreateChatSessionResponse;
import com.dteema.dteema.exception.ChatSessionFullException;
import com.dteema.dteema.exception.ChatSessionNotFoundException;
import com.dteema.dteema.exception.ChatSessionUnauthorizedException;
import com.dteema.dteema.model.User;
import com.dteema.dteema.model.chatting.Session;
import com.dteema.dteema.model.chatting.SessionParticipant;
import com.dteema.dteema.repository.SessionParticipantRepository;
import com.dteema.dteema.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private static final int MAX_PARTICIPANTS = 2;

    private final SessionRepository sessionRepository;
    private final SessionParticipantRepository sessionParticipantRepository;

    @Transactional
    public CreateChatSessionResponse createSession(User creator) {
        Session session = sessionRepository.save(Session.builder()
                .createdBy(creator)
                .build());

        sessionParticipantRepository.save(SessionParticipant.builder()
                .session(session)
                .user(creator)
                .build());

        return CreateChatSessionResponse.builder()
                .sessionId(session.getId())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ChatSessionResponse> getSessions(User user) {
        return sessionParticipantRepository.findByUserIdOrderByJoinedAtDesc(user.getId())
                .stream()
                .map(participant -> new ChatSessionResponse(participant.getSession().getId()))
                .toList();
    }

    @Transactional
    public void joinOrValidateParticipant(UUID sessionId, User user) {
        Session session = sessionRepository.findByIdForUpdate(sessionId)
                .orElseThrow(() -> new ChatSessionNotFoundException("Chat session was not found"));

        if (sessionParticipantRepository.existsBySessionIdAndUserId(sessionId, user.getId())) {
            return;
        }

        long participantCount = sessionParticipantRepository.countBySessionId(sessionId);
        if (participantCount >= MAX_PARTICIPANTS) {
            throw new ChatSessionFullException("This chat key is already used");
        }

        sessionParticipantRepository.save(SessionParticipant.builder()
                .session(session)
                .user(user)
                .build());
    }

    @Transactional(readOnly = true)
    public Session getSessionForParticipant(UUID sessionId, User user) {
        Session session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ChatSessionNotFoundException("Chat session was not found"));

        if (!sessionParticipantRepository.existsBySessionIdAndUserId(sessionId, user.getId())) {
            throw new ChatSessionUnauthorizedException("Only chat participants can use this session");
        }
        return session;
    }
}
