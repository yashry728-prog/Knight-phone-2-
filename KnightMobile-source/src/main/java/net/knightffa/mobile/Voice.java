package net.knightffa.mobile;

import java.util.UUID;

/** Optional voice support. Nothing here depends on another plugin. */
interface Voice {
    /** Puts both players in one private voice group. False if one has no voice mod. */
    boolean join(UUID a, UUID b, String name);

    void leave(UUID player);
}
