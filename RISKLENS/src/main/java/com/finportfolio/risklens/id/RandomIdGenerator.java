package com.finportfolio.risklens.id;

import java.security.SecureRandom;
import java.util.HexFormat;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Default generator: 96 bits from {@link SecureRandom}, rendered as 24 lowercase hex digits. */
@Component
@Profile("!demo")
public class RandomIdGenerator implements IdGenerator {

    private static final int ID_BYTES = 12;

    private final SecureRandom random = new SecureRandom();

    @Override
    public String nextId() {
        byte[] bytes = new byte[ID_BYTES];
        random.nextBytes(bytes);
        return "evl_" + HexFormat.of().formatHex(bytes);
    }
}
