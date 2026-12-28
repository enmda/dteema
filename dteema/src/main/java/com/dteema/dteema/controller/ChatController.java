package com.dteema.dteema.controller;

import com.dteema.dteema.dto.chat.ChatSessionResponse;
import com.dteema.dteema.dto.chat.CreateChatSessionResponse;
import com.dteema.dteema.dto.device.ChatDeviceResponse;
import com.dteema.dteema.dto.device.ClaimKeysRequest;
import com.dteema.dteema.dto.device.ClaimedKeyResponse;
import com.dteema.dteema.model.User;
import com.dteema.dteema.service.ChatService;
import com.dteema.dteema.service.DeviceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final DeviceService deviceService;

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateChatSessionResponse createSession(@AuthenticationPrincipal User user) {
        return chatService.createSession(user);
    }

    @GetMapping("/sessions")
    public List<ChatSessionResponse> getSessions(@AuthenticationPrincipal User user) {
        return chatService.getSessions(user);
    }

    @GetMapping("/sessions/{sessionId}/devices")
    public List<ChatDeviceResponse> getDevices(@PathVariable UUID sessionId,
                                               @AuthenticationPrincipal User user) {
        return deviceService.getChatDevices(sessionId, user);
    }

    @PostMapping("/sessions/{sessionId}/keys/claim")
    public List<ClaimedKeyResponse> claimKeys(@PathVariable UUID sessionId,
                                              @Valid @RequestBody ClaimKeysRequest request,
                                              @AuthenticationPrincipal User user) {
        return deviceService.claimKeys(sessionId, request, user);
    }
}
