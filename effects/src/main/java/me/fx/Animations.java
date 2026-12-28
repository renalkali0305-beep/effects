package me.fx;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.block.data.BlockData;
import org.bukkit.util.Vector;
import org.bukkit.entity.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URL;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.function.IntConsumer;

/** Все модели — display-объекты: без урона и без изменения блоков мира. */
class Animations {
    private final EggEffects plugin;
    private final Set<Entity> spawned = new HashSet<>();
    Animations(EggEffects plugin) { this.plugin = plugin; }

    void clear() { spawned.forEach(Entity::remove); spawned.clear(); }

    /** Деталь модели и её смещение от центра. */
    private record Part(Display e, Vector3f offset) {
        void move(Location center) { e.teleport(center.clone().add(offset.x, offset.y, offset.z)); }
    }

    /** Кто смотрит предпросмотр; null — эффект виден всем. */
    private Player viewer;

    private void hide(Entity e) { if (viewer != null) e.setVisibleByDefault(false); }

    private void reveal(Entity e) {
        spawned.add(e);
        if (viewer != null) viewer.showEntity(plugin, e);
    }

    private void particle(Particle p, Location l, int n) { particle(p, l, n, 0, 0, 0, 1, null); }
    private void particle(Particle p, Location l, int n, double x, double y, double z) { particle(p, l, n, x, y, z, 1, null); }
    private void particle(Particle p, Location l, int n, double x, double y, double z, double speed) { particle(p, l, n, x, y, z, speed, null); }
    private void particle(Particle p, Location l, int n, double x, double y, double z, BlockData data) { particle(p, l, n, x, y, z, 1, data); }
    private void particle(Particle p, Location l, int n, double x, double y, double z, double speed, BlockData data) {
        if (viewer == null) l.getWorld().spawnParticle(p, l, n, x, y, z, speed, data);
        else viewer.spawnParticle(p, l, n, x, y, z, speed, data);
    }

    private void sound(Location l, Sound s, float volume, float pitch) {
        if (viewer == null) l.getWorld().playSound(l, s, volume, pitch);
        else viewer.playSound(l, s, volume, pitch);
    }

    private class Model {
        final List<Part> parts = new ArrayList<>();

        Model block(Location c, Material m, float x, float y, float z, float sx, float sy, float sz) {
            return block(c, m.createBlockData(), x, y, z, sx, sy, sz);
        }

        Model block(Location c, BlockData data, float x, float y, float z, float sx, float sy, float sz) {
            BlockDisplay d = c.getWorld().spawn(c.clone().add(x, y, z), BlockDisplay.class, b -> {
                b.setBlock(data);
                hide(b);
                setup(b, new Vector3f(-sx / 2, -sy / 2, -sz / 2), new Vector3f(sx, sy, sz));
            });
            reveal(d);
            parts.add(new Part(d, new Vector3f(x, y, z)));
            return this;
        }

        Model head(Location c, Player v, float y) {
            ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            meta.setPlayerProfile(v.getPlayerProfile());
            skull.setItemMeta(meta);
            ItemDisplay d = c.getWorld().spawn(c.clone().add(0, y, 0), ItemDisplay.class, i -> {
                i.setItemStack(skull);
                hide(i);
                setup(i, new Vector3f(), new Vector3f(1f, 1f, 1f));
            });
            reveal(d);
            parts.add(new Part(d, new Vector3f(0, y, 0)));
            return this;
        }

        private void setup(Display d, Vector3f shift, Vector3f scale) {
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(shift, new Quaternionf(), scale, new Quaternionf()));
        }

        void move(Location c) { parts.forEach(p -> p.move(c)); }
        void remove() { parts.forEach(p -> { p.e().remove(); spawned.remove(p.e()); }); parts.clear(); }
    }

    /** Целая фигура с полным скином игрока (манекен). */
    private Mannequin clone(Location c, Player v) {
        Mannequin m = c.getWorld().spawn(c, Mannequin.class, d -> {
            d.setProfile(ResolvableProfile.resolvableProfile(v.getPlayerProfile()));
            d.setImmovable(true);
            d.setGravity(false);
            d.setInvulnerable(true);
            d.setCollidable(false);
            d.setPersistent(false);
            d.setDescription(null);
            d.setSilent(true);
            hide(d);
        });
        reveal(m);
        return m;
    }

    private void drop(Entity e) { e.remove(); spawned.remove(e); }

    // Цвета скина по полосам: торс, рука, рука, нога, нога (по 3 полосы сверху вниз)
    private final Map<UUID, Material[][]> skins = new ConcurrentHashMap<>();
    private static final int[][] REGIONS = {{20,20,8}, {44,20,4}, {36,52,4}, {4,20,4}, {20,52,4}};

    void loadSkin(Player p) {
        URL url = p.getPlayerProfile().getTextures().getSkin();
        if (url == null) return;
        UUID id = p.getUniqueId();
        Map<Material, org.bukkit.Color> palette = new HashMap<>();
        for (Material m : Material.values()) {
            String n = m.name();
            if (!n.startsWith("LEGACY_") && (n.endsWith("_WOOL") || n.endsWith("_CONCRETE") || n.endsWith("TERRACOTTA") && !n.contains("GLAZED")))
                palette.put(m, m.createBlockData().getMapColor());
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                BufferedImage img = ImageIO.read(url);
                if (img == null || img.getHeight() < 64) return;
                Material[][] result = new Material[5][3];
                for (int part = 0; part < 5; part++)
                    for (int band = 0; band < 3; band++) {
                        int r = 0, g = 0, b = 0, n = 0;
                        for (int x = 0; x < REGIONS[part][2]; x++)
                            for (int y = 0; y < 4; y++) {
                                int c = img.getRGB(REGIONS[part][0] + x, REGIONS[part][1] + band * 4 + y);
                                if ((c >>> 24) < 128) continue;
                                r += c >> 16 & 255; g += c >> 8 & 255; b += c & 255; n++;
                            }
                        int count = Math.max(1, n), ar = r / count, ag = g / count, ab = b / count;
                        result[part][band] = palette.entrySet().stream().min(Comparator.comparingInt(e -> {
                            var col = e.getValue();
                            int dr = col.getRed() - ar, dg = col.getGreen() - ag, db = col.getBlue() - ab;
                            return dr * dr + dg * dg + db * db;
                        })).map(Map.Entry::getKey).orElse(Material.GRAY_CONCRETE);
                    }
                skins.put(id, result);
            } catch (IOException e) { plugin.getLogger().warning("Скин не загружен: " + e.getMessage()); }
        });
    }

    /** Части тела для разлёта: настоящая голова и конечности в цветах скина. */
    private List<Model> pieces(Location c, Player v) {
        List<Model> list = new ArrayList<>();
        list.add(new Model().head(c, v, 1.7f));
        float[][] place = {{0,.5f}, {-.37f,.23f}, {.37f,.23f}, {-.13f,.24f}, {.13f,.24f}};
        Material[][] colors = skins.get(v.getUniqueId());
        for (int part = 0; part < 5; part++) {
            Model m = new Model();
            float top = part < 3 ? 1.45f : .75f;
            for (int band = 0; band < 3; band++)
                m.block(c, colors == null ? Material.GRAY_CONCRETE : colors[part][band],
                    place[part][0], top - .125f - band * .25f, 0, place[part][1], .25f, .25f);
            list.add(m);
        }
        return list;
    }

    private void run(int ticks, IntConsumer step, Model... models) {
        Player owner = viewer;
        new BukkitRunnable() {
            int t;
            @Override public void run() {
                if (t >= ticks) { for (Model m : models) m.remove(); cancel(); return; }
                viewer = owner;
                try { step.accept(t++); } finally { viewer = null; }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private void boom(Location l) {
        particle(Particle.EXPLOSION_EMITTER, l, 2);
        particle(Particle.FLAME, l, 80, .3, .3, .3, .25);
        particle(Particle.LARGE_SMOKE, l, 50, 1, .5, 1, .05);
        sound(l, Sound.ENTITY_GENERIC_EXPLODE, 2f, .8f);
    }

    void preview(Effect effect, Player p) {
        Location l = p.getLocation();
        Vector dir = l.getDirection().setY(0);
        if (dir.lengthSquared() > .01) l.add(dir.normalize().multiply(4));
        viewer = p;
        try { play(effect, p, l); } finally { viewer = null; }
    }

    void play(Effect effect, Player victim) { play(effect, victim, victim.getLocation()); }

    private void play(Effect effect, Player victim, Location base) {
        base.setYaw(victim.getLocation().getYaw() + 180);
        base.setPitch(0);
        Location grid = base.clone();
        grid.setYaw(0);
        switch (effect) {
            case BURN -> burn(grid, base, victim);
            case ANVIL -> anvil(grid, base, victim);
            case ANGEL -> angel(grid, base, victim);
            case TORNADO -> tornado(grid, base, victim);
            case BLACK_HOLE -> blackHole(grid, base, victim);
            case UFO -> ufo(grid, base, victim);
            case METEOR -> meteor(grid, base, victim);
            case STAKE -> stake(grid, base, victim);
            case EXPLOSION -> { boom(grid.clone().add(0, 1, 0)); scatter(grid, victim, .6f); }
            case DISMEMBER -> {
                sound(base, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 2f, .6f);
                scatter(grid, victim, .22f);
            }
        }
    }

    /** Огонь поднимается снизу вверх, тело сгорает, огонь уходит сверху вниз. */
    private void burn(Location base, Location face, Player v) {
        Mannequin body = clone(face, v);
        Model[] fire = new Model[6];
        for (int i = 0; i < fire.length; i++) fire[i] = new Model();
        sound(base, Sound.ITEM_FIRECHARGE_USE, 1.5f, .8f);
        run(30, t -> {
            if (t <= 10 && t % 2 == 0)
                fire[t / 2].block(base, Material.FIRE, 0, .2f + t / 2 * .33f, 0, .9f, .55f, .9f);
            if (t % 4 == 0) sound(base, Sound.BLOCK_FIRE_AMBIENT, 1.5f, 1f);
            if (t == 16) {
                drop(body);
                particle(Particle.ASH, base.clone().add(0, 1, 0), 80, .3, .6, .3);
                particle(Particle.LARGE_SMOKE, base.clone().add(0, 1, 0), 30, .2, .5, .2, .02);
            }
            if (t >= 20 && t <= 25) fire[25 - t].remove();
            if (t == 25) sound(base, Sound.ENTITY_GENERIC_EXTINGUISH_FIRE, 1f, 1f);
        }, fire);
    }

    private void blackHole(Location base, Location face, Player v) {
        Location center = base.clone().add(0, 3.5, 0);
        Mannequin body = clone(face, v);
        Model hole = new Model().block(center, Material.BLACK_CONCRETE, 0, 0, 0, 1f, 1f, 1f);
        Model ring = new Model();
        for (int i = 0; i < 10; i++) ring.block(center, Material.CRYING_OBSIDIAN, 0, 0, 0, .3f, .3f, .3f);
        sound(base, Sound.BLOCK_PORTAL_TRIGGER, .8f, 1.8f);
        run(38, t -> {
            for (int i = 0; i < ring.parts.size(); i++) {
                double a = i * Math.PI / 5 + t * .3;
                ring.parts.get(i).e().teleport(center.clone().add(Math.cos(a) * 1.5, Math.sin(a) * .4, Math.sin(a) * 1.5));
            }
            particle(Particle.REVERSE_PORTAL, center, 25, .2, .2, .2, .08);
            if (t >= 8 && t < 30) {
                double k = (t - 8) / 22.0;
                Location l = face.clone().add(0, 3.5 * k, 0);
                l.setYaw(face.getYaw() + t * 30);
                body.teleport(l);
                var scale = body.getAttribute(Attribute.SCALE);
                if (scale != null) scale.setBaseValue(1 - .9 * k);
            }
            if (t == 30) { drop(body); sound(base, Sound.ENTITY_ENDERMAN_TELEPORT, 2f, .5f); }
        }, hole, ring);
    }

    private void anvil(Location base, Location face, Player v) {
        Location sky = base.clone().add(0, 12, 0);
        Model anvil = new Model().block(sky, Material.ANVIL, 0, 0, 0, 3f, 3f, 3f);
        Mannequin body = clone(face, v);
        run(34, t -> {
            if (t <= 10) anvil.move(sky.clone().add(0, -10.5 * t * t / 100.0, 0));
            if (t == 10) {
                drop(body);
                sound(base, Sound.BLOCK_ANVIL_LAND, 2f, .6f);
                particle(Particle.BLOCK, base.clone().add(0, .2, 0), 120, 1.2, .1, 1.2, Material.REDSTONE_BLOCK.createBlockData());
                particle(Particle.CLOUD, base.clone().add(0, .2, 0), 60, 1, .1, 1, .15);
            }
        }, anvil);
    }

    private void angel(Location base, Location face, Player v) {
        Mannequin body = clone(face, v);
        double yaw = Math.toRadians(face.getYaw());
        double rx = Math.cos(yaw), rz = Math.sin(yaw);
        Model wings = new Model();
        float[] lift = {0, .25f, .45f, .5f, .3f};
        for (int side = -1; side <= 1; side += 2)
            for (int i = 0; i < 5; i++) {
                double out = side * (.35 + i * .26);
                float x = (float) (rx * out + Math.sin(yaw) * .3), z = (float) (rz * out - Math.cos(yaw) * .3);
                wings.block(base, Material.WHITE_CONCRETE, x, 1.3f + lift[i], z, .28f, .28f, .28f);
                wings.block(base, Material.WHITE_WOOL, x, 1.05f + lift[i] * .6f, z, .22f, .3f, .22f);
            }
        sound(base, Sound.BLOCK_BEACON_ACTIVATE, 1.5f, 1.8f);
        run(45, t -> {
            double y = t * .15;
            body.teleport(face.clone().add(0, y, 0));
            wings.move(base.clone().add(0, y + Math.sin(t * .5) * .15, 0));
            for (double h = 0; h < 9; h += .6) particle(Particle.END_ROD, base.clone().add(0, h, 0), 1, .5, .2, .5, 0);
            if (t % 8 == 0) sound(base, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 1f + t / 50f);
            if (t == 44) { drop(body); particle(Particle.TOTEM_OF_UNDYING, base.clone().add(0, y + 1, 0), 80, .3, .3, .3, .4); }
        }, wings);
    }

    private void tornado(Location base, Location face, Player v) {
        Mannequin body = clone(face, v);
        Model wind = new Model();
        for (int i = 0; i < 28; i++)
            wind.block(base, i % 2 == 0 ? Material.LIGHT_GRAY_STAINED_GLASS : Material.WHITE_STAINED_GLASS, 0, 0, 0, .35f, .25f, .35f);
        run(40, t -> {
            for (int i = 0; i < wind.parts.size(); i++) {
                double h = i * .17, r = .5 + h * .3, a = i * 1.4 + t * .55;
                wind.parts.get(i).e().teleport(base.clone().add(Math.cos(a) * r, h, Math.sin(a) * r));
            }
            particle(Particle.CLOUD, base.clone().add(0, .2, 0), 8, .6, .1, .6, .05);
            if (t % 7 == 0) sound(base, Sound.ENTITY_BREEZE_IDLE_AIR, 2f, .7f);
            if (t < 32) {
                Location l = face.clone().add(Math.cos(t * .4) * .5, t * .14, Math.sin(t * .4) * .5);
                l.setYaw(face.getYaw() + t * 45);
                body.teleport(l);
            } else body.teleport(body.getLocation().add(.6, .8, .2));
            if (t == 39) drop(body);
        }, wind);
    }

    private void ufo(Location base, Location face, Player v) {
        Location sky = base.clone().add(0, 14, 0), hover = base.clone().add(0, 6, 0);
        Model ship = new Model()
            .block(sky, Material.IRON_BLOCK, 0, 0, 0, 3f, .3f, 3f)
            .block(sky, Material.LIGHT_GRAY_CONCRETE, 0, .25f, 0, 2.2f, .25f, 2.2f)
            .block(sky, Material.LIGHT_GRAY_CONCRETE, 0, -.25f, 0, 1.8f, .25f, 1.8f)
            .block(sky, Material.LIME_STAINED_GLASS, 0, .7f, 0, 1.2f, .8f, 1.2f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            ship.block(sky, Material.SEA_LANTERN, (float) Math.cos(a) * 1.6f, 0, (float) Math.sin(a) * 1.6f, .25f, .25f, .25f);
        }
        Mannequin body = clone(face, v);
        sound(base, Sound.BLOCK_BEACON_ACTIVATE, 2f, 1.6f);
        run(50, t -> {
            if (t < 12) ship.move(sky.clone().add(0, -8 * t / 12.0, 0));
            else if (t < 36) {
                for (double y = 0; y < 6; y += .5)
                    particle(Particle.END_ROD, base.clone().add(0, y, 0), 2, .4, .1, .4, 0);
                body.teleport(face.clone().add(0, 4.5 * (t - 12) / 24, 0));
            } else {
                if (t == 36) { drop(body); sound(base, Sound.ENTITY_ENDERMAN_TELEPORT, 2f, 1f); }
                double k = t - 36;
                ship.move(hover.clone().add(k * k / 10, k * k / 14, 0));
            }
        }, ship);
    }

    private void meteor(Location base, Location face, Player v) {
        Location start = base.clone().add(12, 20, 6);
        Model rock = new Model()
            .block(start, Material.MAGMA_BLOCK, 0, 0, 0, 1.6f, 1.6f, 1.6f)
            .block(start, Material.BLACKSTONE, .6f, .5f, .2f, 1f, 1f, 1f)
            .block(start, Material.BLACKSTONE, -.5f, .1f, -.6f, .9f, .9f, .9f)
            .block(start, Material.MAGMA_BLOCK, .1f, -.6f, .6f, .8f, .8f, .8f);
        Mannequin body = clone(face, v);
        run(18, t -> {
            double k = Math.min(1, t / 16.0);
            Location now = start.clone().add(-12 * k, -19.5 * k, -6 * k);
            rock.move(now);
            particle(Particle.FLAME, now, 25, .5, .5, .5, .03);
            particle(Particle.LARGE_SMOKE, now, 8, .5, .5, .5, .01);
            if (t == 16) { rock.remove(); drop(body); boom(base.clone().add(0, .5, 0)); }
        }, rock);
    }

    private void stake(Location base, Location face, Player v) {
        Location under = base.clone().add(0, -2.5, 0);
        Model spike = new Model();
        String[] parts = {"base", "frustum", "tip"};
        for (int i = 0; i < 3; i++)
            spike.block(under, Bukkit.createBlockData("minecraft:pointed_dripstone[vertical_direction=up,thickness=" + parts[i] + "]"),
                0, .4f + i * .8f, 0, 1.6f, .8f, 1.6f);
        Mannequin body = clone(face, v);
        run(40, t -> {
            if (t <= 4) {
                double k = t / 4.0;
                spike.move(under.clone().add(0, 2.5 * k, 0));
                body.teleport(face.clone().add(0, .8 * k, 0));
            }
            if (t == 2) sound(base, Sound.BLOCK_POINTED_DRIPSTONE_LAND, 2f, .6f);
            if (t < 24 && t % 3 == 0)
                particle(Particle.BLOCK, base.clone().add(0, 1.8, 0), 12, .2, .2, .2, Material.REDSTONE_BLOCK.createBlockData());
            if (t == 39) drop(body);
        }, spike);
    }

    /** Разлёт частей тела по дугам. */
    private void scatter(Location base, Player v, float power) {
        List<Model> body = pieces(base, v);
        Random r = new Random();
        List<Vector3f> speed = new ArrayList<>();
        List<Location> centers = new ArrayList<>();
        for (Model m : body) {
            speed.add(new Vector3f((r.nextFloat() - .5f) * power, .25f + r.nextFloat() * power, (r.nextFloat() - .5f) * power));
            centers.add(base.clone());
        }
        particle(Particle.BLOCK, base.clone().add(0, 1, 0), 60, .3, .5, .3, Material.REDSTONE_BLOCK.createBlockData());
        run(30, t -> {
            for (int i = 0; i < body.size(); i++) {
                Vector3f s = speed.get(i);
                Location l = centers.get(i);
                // нижняя деталь не проваливается под землю
                float low = body.get(i).parts.stream().map(p -> p.offset().y).min(Float::compare).orElse(0f);
                if (l.getY() + low <= base.getY() + .15 && s.y < 0) continue;
                l.add(s.x, s.y, s.z);
                body.get(i).move(l);
                s.y -= .09f;
            }
        }, body.toArray(new Model[0]));
    }
}
