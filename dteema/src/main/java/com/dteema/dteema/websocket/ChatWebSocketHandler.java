package com.dteema.dteema.websocket;

import com.dteema.dteema.dto.chat.EnvelopeResponse;
import com.dteema.dteema.dto.chat.SendMessageRequest;
import com.dteema.dteema.dto.chat.WebSocketEnvelopeResponse;
import com.dteema.dteema.dto.chat.WebSocketErrorResponse;
import com.dteema.dteema.dto.chat.WebSocketSentResponse;
import com.dteema.dteema.exception.DeviceListMismatchException;
import com.dteema.dteema.exception.GlobalException;
import com.dteema.dteema.model.User;
import com.dteema.dteema.service.ChatService;
import com.dteema.dteema.service.DeviceService;
import com.dteema.dteema.service.MessageService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Component
@RequiredArgsConstructor
@Slf4j
public class ChatWebSocketHandler extends TextWebSocketHandler {

    private static final String CHAT_PATH_PREFIX = "/ws/chat/";
    private static final String CONNECTION = "connection";
    private static final int SEND_TIME_LIMIT_MS = 10_000;
    private static final int SEND_BUFFER_LIMIT_BYTES = 512 * 1024;

    private final ChatService chatService;
    private final DeviceService deviceService;
    private final MessageService messageService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final ConcurrentHashMap<UUID, Set<Connection>> connectionsByChat = new ConcurrentHashMap<>();

    private record Connection(UUID chatSessionId, UUID deviceId, WebSocketSession socket) {
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession webSocketSession) throws Exception {
        // Several people can write to the same socket at once, which a plain session does not allow.
        WebSocketSession socket = new ConcurrentWebSocketSessionDecorator(
                webSocketSession, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES);
        User user = currentUser(webSocketSession);

        try {
            UUID chatSessionId = extractSessionId(webSocketSession);
            UUID deviceId = extractDeviceId(webSocketSession);
            deviceService.getActiveDevice(deviceId, user);
            chatService.joinOrValidateParticipant(chatSessionId, user);

            Connection connection = new Connection(chatSessionId, deviceId, socket);
            webSocketSession.getAttributes().put(CONNECTION, connection);
            connectionsByChat.compute(chatSessionId, (id, connections) -> {
                Set<Connection> updated = connections == null ? ConcurrentHashMap.newKeySet() : connections;
                updated.add(connection);
                return updated;
            });
        } catch (GlobalException | IllegalArgumentException ex) {
            send(socket, error(ex.getMessage(), null));
            socket.close(CloseStatus.POLICY_VIOLATION);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession webSocketSession, TextMessage textMessage) throws Exception {
        Connection connection = (Connection) webSocketSession.getAttributes().get(CONNECTION);
        if (connection == null) {
            return;
        }

        SendMessageRequest request;
        try {
            request = objectMapper.readValue(textMessage.getPayload(), SendMessageRequest.class);
        } catch (JacksonException ex) {
            request = null;
        }
        if (request == null) {
            send(connection.socket(), error("Invalid message payload", null));
            return;
        }

        Set<ConstraintViolation<SendMessageRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            send(connection.socket(), error(violations.iterator().next().getMessage(), request.messageId()));
            return;
        }

        MessageService.SentMessage sent;
        try {
            sent = messageService.send(
                    connection.chatSessionId(), currentUser(webSocketSession), connection.deviceId(), request);
        } catch (DeviceListMismatchException ex) {
            send(connection.socket(), WebSocketErrorResponse.builder()
                    .type("ERROR")
                    .message(ex.getMessage())
                    .messageId(request.messageId())
                    .missingDevices(ex.getMissingDevices())
                    .unknownDevices(ex.getUnknownDevices())
                    .build());
            return;
        } catch (GlobalException ex) {
            send(connection.socket(), error(ex.getMessage(), request.messageId()));
            return;
        }

        send(connection.socket(), new WebSocketSentResponse("SENT", request.messageId(), sent.createdAt()));
        deliver(connection.chatSessionId(), sent);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession webSocketSession, CloseStatus status) {
        Connection connection = (Connection) webSocketSession.getAttributes().get(CONNECTION);
        if (connection == null) {
            return;
        }

        connectionsByChat.computeIfPresent(connection.chatSessionId(), (id, connections) -> {
            connections.remove(connection);
            return connections.isEmpty() ? null : connections;
        });
    }

    private void deliver(UUID chatSessionId, MessageService.SentMessage sent) {
        for (Connection connection : connectionsByChat.getOrDefault(chatSessionId, Set.of())) {
            EnvelopeResponse envelope = sent.envelopes().get(connection.deviceId());
            if (envelope == null) {
                continue;
            }
            try {
                send(connection.socket(), new WebSocketEnvelopeResponse("MESSAGE", envelope));
            } catch (Exception ex) {
                // The envelope stays stored, so the device gets it when it asks for pending messages.
                log.warn("Could not deliver an envelope live: {}", ex.getMessage());
            }
        }
    }

    private void send(WebSocketSession socket, Object payload) throws IOException {
        if (socket.isOpen()) {
            socket.sendMessage(new TextMessage(objectMapper.writeValueAsString(payload)));
        }
    }

    private WebSocketErrorResponse error(String message, UUID messageId) {
        return WebSocketErrorResponse.builder().type("ERROR").message(message).messageId(messageId).build();
    }

    private User currentUser(WebSocketSession webSocketSession) {
        AuthenticatedUserPrincipal principal = (AuthenticatedUserPrincipal) webSocketSession.getPrincipal();
        return principal.user();
    }

    private UUID extractSessionId(WebSocketSession webSocketSession) {
        URI uri = webSocketSession.getUri();
        if (uri == null || uri.getPath() == null || !uri.getPath().startsWith(CHAT_PATH_PREFIX)) {
            throw new IllegalArgumentException("Chat session id is missing");
        }

        return parseId(uri.getPath().substring(CHAT_PATH_PREFIX.length()), "Chat session id is not valid");
    }

    private UUID extractDeviceId(WebSocketSession webSocketSession) {
        String deviceId = UriComponentsBuilder.fromUri(webSocketSession.getUri())
                .build()
                .getQueryParams()
                .getFirst("deviceId");
        if (deviceId == null) {
            throw new IllegalArgumentException("Device id is missing");
        }

        return parseId(deviceId, "Device id is not valid");
    }

    private UUID parseId(String value, String errorMessage) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(errorMessage);
        }
    }
}
