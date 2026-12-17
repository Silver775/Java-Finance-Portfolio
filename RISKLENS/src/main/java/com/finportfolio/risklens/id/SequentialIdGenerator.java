package com.finportfolio.risklens.id;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Demo-profile generator producing predictable ids so the demo output is deterministic. */
@Component
@Profile("demo")
public class SequentialIdGenerator implements IdGenerator {

    private final AtomicLong counter = new AtomicLong();

    @Override
    public String nextId() {
        return String.format(Locale.ROOT, "evl_%024x", counter.incrementAndGet());
    }
}
