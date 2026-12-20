package com.fiapx.videoworker.application.port;

import java.time.Instant;

public interface ClockPort {

    Instant now();
}
