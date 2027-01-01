package me.axoauction;

import java.util.UUID;

/** A pending delivery: item bytes, or money when item is null. */
public record Claim(String id, UUID owner, byte[] item, double money, String reason, long created) {
    public boolean isMoney() { return item == null; }

    public static Claim item(UUID owner, byte[] item, String reason) {
        return new Claim(UUID.randomUUID().toString(), owner, item, 0, reason, System.currentTimeMillis());
    }

    public static Claim money(UUID owner, double money, String reason) {
        return new Claim(UUID.randomUUID().toString(), owner, null, money, reason, System.currentTimeMillis());
    }
}
