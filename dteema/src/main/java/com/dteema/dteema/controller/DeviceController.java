package com.dteema.dteema.controller;

import com.dteema.dteema.dto.chat.EnvelopeResponse;
import com.dteema.dteema.dto.device.AcknowledgeEnvelopesRequest;
import com.dteema.dteema.dto.device.DeviceResponse;
import com.dteema.dteema.dto.device.RegisterDeviceRequest;
import com.dteema.dteema.dto.device.UploadKeysRequest;
import com.dteema.dteema.model.User;
import com.dteema.dteema.service.DeviceService;
import com.dteema.dteema.service.MessageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceService deviceService;
    private final MessageService messageService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DeviceResponse register(@Valid @RequestBody RegisterDeviceRequest request,
                                   @AuthenticationPrincipal User user) {
        return deviceService.register(request, user);
    }

    @GetMapping
    public List<DeviceResponse> getDevices(@AuthenticationPrincipal User user) {
        return deviceService.getDevices(user);
    }

    @DeleteMapping("/{deviceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID deviceId, @AuthenticationPrincipal User user) {
        deviceService.revoke(deviceId, user);
    }

    @PostMapping("/{deviceId}/keys")
    public DeviceResponse uploadKeys(@PathVariable UUID deviceId,
                                     @Valid @RequestBody UploadKeysRequest request,
                                     @AuthenticationPrincipal User user) {
        return deviceService.uploadKeys(deviceId, request, user);
    }

    @GetMapping("/{deviceId}/envelopes")
    public List<EnvelopeResponse> getPendingEnvelopes(@PathVariable UUID deviceId,
                                                      @RequestParam(defaultValue = "100") int limit,
                                                      @AuthenticationPrincipal User user) {
        return messageService.getPending(deviceId, limit, user);
    }

    @PostMapping("/{deviceId}/envelopes/ack")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acknowledgeEnvelopes(@PathVariable UUID deviceId,
                                     @Valid @RequestBody AcknowledgeEnvelopesRequest request,
                                     @AuthenticationPrincipal User user) {
        messageService.acknowledge(deviceId, request.envelopeIds(), user);
    }
}
