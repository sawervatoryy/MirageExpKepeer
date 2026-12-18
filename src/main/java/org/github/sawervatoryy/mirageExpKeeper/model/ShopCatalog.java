package org.github.sawervatoryy.mirageExpKeeper.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ассортимент магазина. Редактор работает с копией и заменяет оригинал при сохранении. */
public final class ShopCatalog {

    private boolean artifactEnabled;
    private Price artifactPrice;
    private final List<ShopItem> items;
    private final Map<String, EffectOffer> effects;

    public ShopCatalog(boolean artifactEnabled, Price artifactPrice,
                       List<ShopItem> items, Map<String, EffectOffer> effects) {
        this.artifactEnabled = artifactEnabled;
        this.artifactPrice = artifactPrice;
        this.items = new ArrayList<>(items);
        this.effects = new LinkedHashMap<>(effects);
    }

    public ShopCatalog copy() {
        return new ShopCatalog(artifactEnabled, artifactPrice, items, effects);
    }

    public boolean artifactEnabled() {
        return artifactEnabled;
    }

    public void artifactEnabled(boolean value) {
        artifactEnabled = value;
    }

    public Price artifactPrice() {
        return artifactPrice;
    }

    public void artifactPrice(Price value) {
        artifactPrice = value;
    }

    public List<ShopItem> items() {
        return items;
    }

    public Map<String, EffectOffer> effects() {
        return effects;
    }
}
