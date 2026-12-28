package me.eggcore;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import me.fx.EggEconomy;
import me.fx.EggEffects;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.*;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

public class EggCore extends JavaPlugin implements EggEconomy {
    private final MiniMessage mm = MiniMessage.miniMessage();
    private File file;
    private boolean tabWarned;
    private YamlConfiguration data;

    @Override public void onEnable() {
        saveDefaultConfig();
        file = new File(getDataFolder(), "eggs.yml");
        data = YamlConfiguration.loadConfiguration(file);
        getServer().getServicesManager().register(EggEconomy.class, this, this, ServicePriority.Normal);
        getServer().getScheduler().runTaskTimer(this, () -> Bukkit.getOnlinePlayers().forEach(this::update), 20, 20);
    }

    @Override public long balance(UUID id) {
        return data.getLong(id.toString(), getConfig().getLong("start-balance"));
    }

    private void set(UUID id, long amount) {
        data.set(id.toString(), amount);
        try { data.save(file); } catch (IOException e) { getLogger().warning("Не сохранить eggs.yml: " + e.getMessage()); }
    }

    @Override public boolean take(UUID id, long amount) {
        long have = balance(id);
        if (amount < 0 || have < amount) return false;
        set(id, have - amount);
        return true;
    }

    private void say(CommandSender to, String text) { to.sendMessage(Component.text(text, NamedTextColor.AQUA)); }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        if (sub.isEmpty() && sender instanceof Player p) { say(p, "Яички: " + balance(p.getUniqueId())); return true; }
        if (sub.equals("buy")) { sender.sendMessage(mm.deserialize(getConfig().getString("buy-message"))); return true; }
        boolean admin = sender.hasPermission("eggcore.admin");
        if (sub.equals("reload") && admin) { reloadConfig(); say(sender, "Конфиг перезагружен"); return true; }
        if (args.length == 3 && (sub.equals("pay") || admin && (sub.equals("give") || sub.equals("set")))) {
            Player target = Bukkit.getPlayerExact(args[1]);
            long n;
            try { n = Long.parseLong(args[2]); } catch (NumberFormatException e) { n = -1; }
            if (target == null) { say(sender, "Игрок не в сети"); return true; }
            if (n < 0 || n > 1_000_000_000L || n == 0 && !sub.equals("set")) { say(sender, "Неверная сумма"); return true; }
            UUID to = target.getUniqueId();
            if (sub.equals("pay")) {
                if (!(sender instanceof Player p) || p.equals(target)) { say(sender, "Так перевести нельзя"); return true; }
                if (!take(p.getUniqueId(), n)) { say(p, "Не хватает яичек"); return true; }
                set(to, balance(to) + n);
                say(p, "Ты перевёл " + n + " яичек игроку " + target.getName());
                say(target, p.getName() + " перевёл тебе " + n + " яичек");
            } else {
                set(to, sub.equals("set") ? n : balance(to) + n);
                say(sender, "Баланс " + target.getName() + ": " + balance(to));
            }
            return true;
        }
        say(sender, "/egg, /egg pay <ник> <сумма>, /egg buy" + (admin ? ", /egg give|set <ник> <сумма>, /egg reload" : ""));
        return true;
    }

    /** Берёт команду из данных TeamSystem: они обновляются сразу после create/accept/kick. */
    private String team(Player p) {
        var teamSystem = Bukkit.getPluginManager().getPlugin("TeamSystem");
        if (teamSystem != null && teamSystem.isEnabled()) {
            var teams = teamSystem.getConfig().getConfigurationSection("teams");
            if (teams != null) {
                String prefix = p.getUniqueId() + "|";
                for (String key : teams.getKeys(false))
                    if (teams.getStringList(key + ".members").stream().anyMatch(m -> m.startsWith(prefix)))
                        return teams.getString(key + ".name", key);
            }
        }
        return getConfig().getString("no-team");
    }

    /** Таб: цвет ника из /effects плюс название команды. */
    private void updateTab(Player p, String team) {
        Component name = p.displayName();
        if (!team.equals(getConfig().getString("no-team")))
            name = name.append(Component.text(" " + team, NamedTextColor.GRAY));
        p.playerListName(name);
        updateTabPlugin(p, team);
    }

    /** Плагин TAB сам рисует таб, поэтому цвет и команду передаём через его API. */
    private void updateTabPlugin(Player p, String team) {
        var tab = Bukkit.getPluginManager().getPlugin("TAB");
        if (tab == null || !tab.isEnabled()) return;
        try {
            Class<?> api = Class.forName("me.neznamy.tab.api.TabAPI", true, tab.getClass().getClassLoader());
            Object instance = api.getMethod("getInstance").invoke(null);
            var getPlayer = api.getMethod("getPlayer", UUID.class);
            Object tp = getPlayer.invoke(instance, p.getUniqueId());
            if (tp == null) return;
            Class<?> player = getPlayer.getReturnType();
            var effects = (EggEffects) Bukkit.getPluginManager().getPlugin("EggEffects");
            String color = effects.colorOf(p.getUniqueId());
            String code = null, gradient = null;
            if (color != null) {
                code = LegacyComponentSerializer.legacyAmpersand()
                    .serialize(Component.text("x", NamedTextColor.NAMES.value(color))).substring(0, 2);
                StringBuilder b = new StringBuilder();
                String nick = p.getName();
                for (int i = 0; i < nick.length(); i++)
                    b.append(String.format("&#%06x", effects.shade(color, i, nick.length()))).append(nick.charAt(i));
                gradient = b.toString();
            }

            var getList = api.getMethod("getTabListFormatManager");
            Object list = getList.invoke(instance);
            if (list != null) {
                Class<?> type = getList.getReturnType();
                type.getMethod("setName", player, String.class).invoke(list, tp, gradient);
                type.getMethod("setSuffix", player, String.class).invoke(list, tp,
                    team.equals(getConfig().getString("no-team")) ? null : " &7" + team);
            }
            var getTags = api.getMethod("getNameTagManager");
            Object tags = getTags.invoke(instance);
            if (tags != null) {
                Class<?> type = getTags.getReturnType();
                String original = (String) type.getMethod("getOriginalPrefix", player).invoke(tags, tp);
                type.getMethod("setPrefix", player, String.class).invoke(tags, tp,
                    code == null ? null : (original == null ? "" : original) + code);
            }
        } catch (ReflectiveOperationException e) {
            if (!tabWarned) getLogger().warning("Не удалось подключиться к TAB: " + e);
            tabWarned = true;
        }
    }

    private void update(Player p) {
        Scoreboard board = p.getScoreboard();
        if (board.equals(Bukkit.getScoreboardManager().getMainScoreboard())) {
            board = Bukkit.getScoreboardManager().getNewScoreboard();
            p.setScoreboard(board);
        }
        String team = team(p);
        updateTab(p, team);
        TagResolver values = TagResolver.resolver(
            Placeholder.unparsed("name", p.getName()),
            Placeholder.unparsed("team", team),
            Placeholder.unparsed("kills", String.valueOf(p.getStatistic(Statistic.PLAYER_KILLS))),
            Placeholder.unparsed("deaths", String.valueOf(p.getStatistic(Statistic.DEATHS))),
            Placeholder.unparsed("eggs", String.valueOf(balance(p.getUniqueId()))));
        Component title = mm.deserialize(getConfig().getString("title"), values);
        Objective o = board.getObjective("egg");
        if (o == null) {
            o = board.registerNewObjective("egg", Criteria.DUMMY, title);
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
        }
        o.displayName(title);
        List<String> lines = getConfig().getStringList("lines");
        for (int i = 0; i < 15; i++) {
            String key = "line" + i;
            if (i >= lines.size()) { board.resetScores(key); continue; }
            Score s = o.getScore(key);
            s.setScore(15 - i);
            s.customName(mm.deserialize(lines.get(i), values));
        }
        mirrorTeams(board);
    }

    /** Переносит цвета ников и команды с общего скорборда на личный. */
    private void mirrorTeams(Scoreboard board) {
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        for (Player other : Bukkit.getOnlinePlayers()) {
            Team source = main.getEntryTeam(other.getName());
            Team current = board.getEntryTeam(other.getName());
            if (source == null) { if (current != null) current.removeEntry(other.getName()); continue; }
            Team copy = board.getTeam(source.getName());
            if (copy == null) copy = board.registerNewTeam(source.getName());
            copy.color(source.hasColor() ? NamedTextColor.nearestTo(source.color()) : null);
            copy.prefix(source.prefix());
            copy.suffix(source.suffix());
            if (!copy.hasEntry(other.getName())) copy.addEntry(other.getName());
        }
    }
}
