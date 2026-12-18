package org.github.sawervatoryy.mirageExpKeeper.model;

/** Товар вкладки «Предметы»: base64 от {@code ItemStack#serializeAsBytes()} и цена. */
public record ShopItem(String id, String data, Price price) {
}
