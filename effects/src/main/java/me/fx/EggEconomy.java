package me.fx;

import java.util.UUID;

/** Этот интерфейс реализует второй плагин с валютой. */
public interface EggEconomy {
    long balance(UUID player);
    /** Списывает яички; false, если не хватает. */
    boolean take(UUID player, long amount);
}
