package com.acooldog.toolbox.route.domain.service;

import org.junit.Test;
import static org.junit.Assert.*;

public class SnapRequestTest {
    @Test public void staleResponseDoesNotConsumeNewRequest() {
        SnapRequest snap = new SnapRequest();
        Object draft = new Object();
        long first = snap.start(draft);
        assertThrows(IllegalStateException.class, () -> snap.start(draft));
        snap.cancel();
        long second = snap.start(draft);
        assertFalse(snap.consume(first, draft));
        assertTrue(snap.consume(second, draft));
        assertFalse(snap.consume(second, draft));
        assertFalse(snap.consume(snap.start(draft), new Object()));
    }
}
