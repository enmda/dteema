package com.dteema.dteema.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Set;
import java.util.UUID;

@Getter
public class DeviceListMismatchException extends GlobalException {

    private final Set<UUID> missingDevices;
    private final Set<UUID> unknownDevices;

    public DeviceListMismatchException(Set<UUID> missingDevices, Set<UUID> unknownDevices) {
        super(HttpStatus.CONFLICT, "Message must be encrypted for every other device in the chat");
        this.missingDevices = missingDevices;
        this.unknownDevices = unknownDevices;
    }
}
