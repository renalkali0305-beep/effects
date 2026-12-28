package me.fx;

import org.bukkit.Material;

enum Effect {
    UFO("НЛО", Material.END_CRYSTAL, "#69f0ae:#00b0ff", "Легендарный", "Пришельцы заберут", "твою жертву с собой"),
    METEOR("Метеорит", Material.MAGMA_BLOCK, "#ffab40:#ff1744", "Эпический", "Удар прямо с неба,", "от которого не уйти"),
    STAKE("Кол из земли", Material.POINTED_DRIPSTONE, "#d7ccc8:#8d6e63", "Эпический", "Острая сосулька", "пронзает снизу"),
    EXPLOSION("Взрыв", Material.TNT, "#ff5252:#ffd740", "Обычный", "Громко, ярко", "и на куски"),
    DISMEMBER("На части", Material.IRON_AXE, "#ef9a9a:#b71c1c", "Редкий", "Тело распадается", "по частям"),
    BURN("Сгорание", Material.BLAZE_POWDER, "#ffea00:#ff6d00", "Редкий", "Пламя поглощает тело", "и угасает"),
    ANVIL("Наковальня", Material.ANVIL, "#eceff1:#607d8b", "Эпический", "Тяжёлый аргумент", "сверху"),
    ANGEL("Ангел", Material.FEATHER, "#fffde7:#ffd54f", "Легендарный", "Крылья и свет", "уносят в небеса"),
    TORNADO("Торнадо", Material.BREEZE_ROD, "#e0f7fa:#4dd0e1", "Редкий", "Вихрь закружит", "и выбросит прочь"),
    BLACK_HOLE("Чёрная дыра", Material.ENDER_EYE, "#ea80fc:#651fff", "Легендарный", "Засасывает жертву", "в пустоту");

    final String title, gradient, rarity, line1, line2;
    final Material icon;
    Effect(String title, Material icon, String gradient, String rarity, String line1, String line2) {
        this.title = title; this.icon = icon; this.gradient = gradient;
        this.rarity = rarity; this.line1 = line1; this.line2 = line2;
    }
}
