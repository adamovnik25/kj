package me.axoauction;

import java.util.UUID;

public record Sale(UUID seller, String sellerName, UUID buyer, String buyerName, byte[] item, String itemKey,
                   int amount, double price, double tax, long time) {}
