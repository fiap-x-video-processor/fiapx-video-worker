package com.fiapx.videoworker.infrastructure.system;

import com.fiapx.videoworker.application.port.IdGeneratorPort;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class UuidGeneratorAdapter implements IdGeneratorPort {

    @Override
    public String generate() {
        return UUID.randomUUID().toString();
    }
}
