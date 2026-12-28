package me.fx;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Team;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class EggEffects extends JavaPlugin implements Listener {
    private File file;
    YamlConfiguration data;
    Animations animations;

    @Override public void onEnable() {
        saveDefaultConfig();
        file = new File(getDataFolder(), "players.yml");
        data = YamlConfiguration.loadConfiguration(file);
        animations = new Animations(this);
        Menu menu = new Menu(this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(menu, this);
        getCommand("effects").setExecutor((sender, cmd, label, args) -> {
            if (sender instanceof Player p) menu.openMain(p);
            return true;
        });
        Bukkit.getOnlinePlayers().forEach(p -> { applyColor(p); animations.loadSkin(p); });
        getServer().getScheduler().runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(this::applyColor), 20, 20);
    }

    @Override public void onDisable() { animations.clear(); }

    String path(Player p, String key) { return p.getUniqueId() + "." + key; }

    boolean owns(Player p, String id) {
        return p.hasPermission("eggeffects.free") || data.getStringList(path(p, "owned")).contains(id);
    }

    boolean buy(Player p, String id, long price) {
        EggEconomy eco = Bukkit.getServicesManager().load(EggEconomy.class);
        if (eco == null) { p.sendMessage(Component.text("Валюта «яички» ещё не подключена.", NamedTextColor.RED)); return false; }
        if (!eco.take(p.getUniqueId(), price)) { p.sendMessage(Component.text("Не хватает яичек!", NamedTextColor.RED)); return false; }
        List<String> owned = data.getStringList(path(p, "owned"));
        owned.add(id);
        data.set(path(p, "owned"), owned);
        save();
        return true;
    }

    void save() {
        try { data.save(file); } catch (IOException e) { getLogger().warning("Не сохранить players.yml: " + e.getMessage()); }
    }

    /** Градиент каждого цвета: от яркого к более тёмному. */
    private static final Map<String, int[]> GRADIENTS = Map.ofEntries(
        Map.entry("red", new int[]{0xff6b6b, 0xc62828}), Map.entry("gold", new int[]{0xffca28, 0xef7c00}),
        Map.entry("yellow", new int[]{0xffff8d, 0xf9a825}), Map.entry("green", new int[]{0xb2ff59, 0x43a047}),
        Map.entry("dark_green", new int[]{0x43a047, 0x1b5e20}), Map.entry("aqua", new int[]{0x84ffff, 0x00acc1}),
        Map.entry("dark_aqua", new int[]{0x26c6da, 0x00695c}), Map.entry("blue", new int[]{0x4fa3ff, 0x1a36c9}),
        Map.entry("light_purple", new int[]{0xff9cff, 0xd81b9c}), Map.entry("dark_purple", new int[]{0xb456e0, 0x6a1b9a}),
        Map.entry("gray", new int[]{0xeceff1, 0x78909c}), Map.entry("dark_red", new int[]{0xe53935, 0x7f0000}));

    /** Выбранный цвет игрока или null. Берётся из players.yml, поэтому переживает перезаход. */
    public String colorOf(UUID id) {
        String name = data.getString(id + ".color");
        return name != null && GRADIENTS.containsKey(name) ? name : null;
    }

    /** RGB для буквы с номером i из length. */
    public int shade(String color, int i, int length) {
        int[] g = GRADIENTS.get(color);
        double k = length < 2 ? 0 : (double) i / (length - 1);
        int result = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int from = g[0] >> shift & 255, to = g[1] >> shift & 255;
            result |= (int) Math.round(from + (to - from) * k) << shift;
        }
        return result;
    }

    /** Вызывается при входе, после выбора и раз в секунду: другие плагины не смогут сбить цвет. */
    void applyColor(Player p) {
        String name = colorOf(p.getUniqueId());
        Component shown = null;
        if (name != null) {
            var builder = Component.text();
            String nick = p.getName();
            for (int i = 0; i < nick.length(); i++)
                builder.append(Component.text(nick.charAt(i), TextColor.color(shade(name, i, nick.length()))));
            shown = builder.build();
        }
        p.displayName(shown);
        // над головой Minecraft позволяет только один стандартный цвет на весь ник
        var board = Bukkit.getScoreboardManager().getMainScoreboard();
        Team old = board.getEntryTeam(p.getName());
        String teamName = name == null ? null : "fx_" + name;
        if (old != null && old.getName().startsWith("fx_") && !old.getName().equals(teamName)) old.removeEntry(p.getName());
        if (name == null) return;
        Team team = board.getTeam(teamName);
        if (team == null) team = board.registerNewTeam(teamName);
        team.color(NamedTextColor.NAMES.value(name));
        if (!team.hasEntry(p.getName())) team.addEntry(p.getName());
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        applyColor(e.getPlayer());
        animations.loadSkin(e.getPlayer());
    }

    @EventHandler public void onDeath(PlayerDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || killer.equals(e.getEntity())) return;
        String id = data.getString(path(killer, "effect"));
        for (Effect effect : Effect.values())
            if (effect.name().equals(id)) animations.play(effect, e.getEntity());
    }
}
