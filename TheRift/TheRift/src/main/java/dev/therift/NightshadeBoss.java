package dev.therift;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The Nightshade King. A scaled-up Wither Skeleton in dyed armor with a block-display "model"
 * (cape, horns, shoulder spikes, glowing eyes) - no resource pack required.
 */
public final class NightshadeBoss {

    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(88, 0, 140), 1.8f);
    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(170, 0, 60), 1.6f);

    private final TheRiftPlugin plugin;
    private final Random rnd = new Random();
    private final List<BlockDisplay> parts = new ArrayList<>();
    private WitherSkeleton boss;
    private BossBar bar;
    private BukkitRunnable loop;
    private int tick = 0, nextAttack = 80, busyUntil = 0, lastAttack = -1;
    private boolean phase2 = false;

    public NightshadeBoss(TheRiftPlugin plugin) { this.plugin = plugin; }

    public boolean isAlive() { return boss != null && boss.isValid() && !boss.isDead(); }

    // ------------------------------------------------------------------ spawn

    public void spawn(Location loc) {
        World w = loc.getWorld();
        boss = w.spawn(loc, WitherSkeleton.class, ws -> {
            attr(ws, Attribute.MAX_HEALTH, 450);
            attr(ws, Attribute.ATTACK_DAMAGE, 5);
            attr(ws, Attribute.MOVEMENT_SPEED, 0.27);
            attr(ws, Attribute.KNOCKBACK_RESISTANCE, 0.8);
            attr(ws, Attribute.FOLLOW_RANGE, 40);
            attr(ws, Attribute.SCALE, 1.8);
            ws.setHealth(450);
            ws.customName(Component.text("The Nightshade King", TextColor.color(0x8A2BE2), TextDecoration.BOLD));
            ws.setCustomNameVisible(false);
            ws.setPersistent(false);
            ws.setRemoveWhenFarAway(false);
            ws.setCanPickupItems(false);
            ws.getPersistentDataContainer().set(plugin.bossKey, PersistentDataType.BYTE, (byte) 1);
            EntityEquipment eq = ws.getEquipment();
            eq.setItemInMainHand(new ItemStack(Material.NETHERITE_SWORD));
            eq.setChestplate(dyed(Material.LEATHER_CHESTPLATE, 0x14001F));
            eq.setLeggings(dyed(Material.LEATHER_LEGGINGS, 0x0D0014));
            eq.setBoots(dyed(Material.LEATHER_BOOTS, 0x0D0014));
            eq.setItemInMainHandDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
        });

        // --- model parts: (block, translation xyz, scale xyz, tilt, glow). Local space, +Z = front.
        part(w, loc, Material.BLACK_WOOL,        -0.65f, 0.7f, -0.55f,  1.3f, 2.6f, 0.1f,  0f,     false); // cape
        part(w, loc, Material.CRYING_OBSIDIAN,   -0.65f, 0.7f, -0.58f,  1.3f, 0.15f, 0.12f, 0f,    false); // cape trim
        part(w, loc, Material.CRYING_OBSIDIAN,   -1.2f, 2.9f, -0.2f,   0.5f, 0.5f, 0.5f,   0f,     false); // left shoulder
        part(w, loc, Material.CRYING_OBSIDIAN,    0.7f, 2.9f, -0.2f,   0.5f, 0.5f, 0.5f,   0f,     false); // right shoulder
        part(w, loc, Material.OBSIDIAN,          -1.05f, 3.35f, -0.05f, 0.15f, 0.8f, 0.15f, 0.35f, false); // left spike
        part(w, loc, Material.OBSIDIAN,           0.95f, 3.35f, -0.05f, 0.15f, 0.8f, 0.15f, -0.35f, false);// right spike
        part(w, loc, Material.CRYING_OBSIDIAN,   -0.45f, 4.15f, -0.1f,  0.18f, 0.95f, 0.18f, 0.45f, false); // left horn
        part(w, loc, Material.CRYING_OBSIDIAN,    0.35f, 4.15f, -0.1f,  0.18f, 0.95f, 0.18f, -0.45f, false);// right horn
        part(w, loc, Material.AMETHYST_BLOCK,    -0.38f, 3.75f, 0.52f,  0.22f, 0.1f, 0.06f, 0f,     true);  // left eye
        part(w, loc, Material.AMETHYST_BLOCK,     0.16f, 3.75f, 0.52f,  0.22f, 0.1f, 0.06f, 0f,     true);  // right eye

        bar = Bukkit.createBossBar("The Nightshade King", BarColor.PURPLE, BarStyle.SEGMENTED_10);
        bar.setProgress(1.0);

        w.playSound(loc, Sound.ENTITY_WITHER_SPAWN, 2f, 0.5f);
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) < 40 * 40)
                p.showTitle(Title.title(Component.text("THE NIGHTSHADE KING", NamedTextColor.DARK_PURPLE),
                        Component.text("awakens", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofSeconds(1))));
        }

        loop = new BukkitRunnable() {
            @Override
            public void run() { tickBoss(); }
        };
        loop.runTaskTimer(plugin, 0L, 1L);
    }

    private void attr(LivingEntity e, Attribute a, double v) {
        AttributeInstance ai = e.getAttribute(a);
        if (ai != null) ai.setBaseValue(v);
    }

    private ItemStack dyed(Material m, int rgb) {
        ItemStack i = new ItemStack(m);
        LeatherArmorMeta lm = (LeatherArmorMeta) i.getItemMeta();
        lm.setColor(Color.fromRGB(rgb));
        i.setItemMeta(lm);
        return i;
    }

    private void part(World w, Location at, Material m, float tx, float ty, float tz,
                      float sx, float sy, float sz, float rotZ, boolean glow) {
        BlockDisplay d = w.spawn(at, BlockDisplay.class, bd -> {
            bd.setBlock(m.createBlockData());
            bd.setPersistent(false);
            bd.setTeleportDuration(1);
            if (glow) bd.setBrightness(new Display.Brightness(15, 15));
            bd.setTransformation(new Transformation(new Vector3f(tx, ty, tz), new AxisAngle4f(rotZ, 0, 0, 1),
                    new Vector3f(sx, sy, sz), new AxisAngle4f()));
        });
        parts.add(d);
    }

    // ------------------------------------------------------------------- loop

    private void tickBoss() {
        if (!isAlive()) { cleanup(); return; }
        tick++;

        // model follows the boss
        Location l = boss.getLocation();
        l.setPitch(0);
        for (BlockDisplay d : parts) d.teleport(l);

        if (tick % 4 == 0) {
            World w = boss.getWorld();
            for (int i = 0; i < 3; i++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                w.spawnParticle(Particle.DUST, l.getX() + Math.cos(a) * 1.3, l.getY() + rnd.nextDouble() * 4.2,
                        l.getZ() + Math.sin(a) * 1.3, 1, 0, 0, 0, 0, PURPLE);
            }
            w.spawnParticle(Particle.SQUID_INK, l.getX(), l.getY() + 0.2, l.getZ(), 2, 0.7, 0.1, 0.7, 0.01);
        }

        if (tick % 5 == 0) updateBar();

        if (tick % 20 == 0) {
            Player t = nearest(40);
            if (t != null) boss.setTarget(t);
        }

        double max = boss.getAttribute(Attribute.MAX_HEALTH).getValue();
        if (!phase2 && boss.getHealth() <= max * 0.5) enterPhase2();

        if (tick >= nextAttack && tick >= busyUntil) attack();
    }

    private void updateBar() {
        double max = boss.getAttribute(Attribute.MAX_HEALTH).getValue();
        bar.setProgress(Math.max(0, Math.min(1, boss.getHealth() / max)));
        for (Player p : boss.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(boss.getLocation()) <= 50 * 50) bar.addPlayer(p);
            else bar.removePlayer(p);
        }
    }

    private void enterPhase2() {
        phase2 = true;
        attr(boss, Attribute.MOVEMENT_SPEED, 0.34);
        bar.setColor(BarColor.RED);
        World w = boss.getWorld();
        w.playSound(boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 2f, 0.4f);
        for (Player p : targets(40))
            p.showTitle(Title.title(Component.text("THE SHADOWS DEEPEN", NamedTextColor.DARK_RED), Component.empty(),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(500))));
    }

    // ---------------------------------------------------------------- attacks

    private void attack() {
        List<Player> ts = targets(32);
        if (ts.isEmpty()) { nextAttack = tick + 20; return; }
        Player target = ts.get(rnd.nextInt(ts.size()));

        int choice;
        do { choice = rnd.nextInt(phase2 ? 5 : 4); } while (choice == lastAttack);
        lastAttack = choice;

        int duration;
        switch (choice) {
            case 0 -> { slam(7, 14, 28); duration = 34; }                     // Shadow Slam
            case 1 -> { bolts(ts); duration = 34; }                           // Poison Bolts
            case 2 -> { shadowStep(target); duration = 30; }                  // Shadow Step
            case 3 -> { summon(target); duration = 25; }                      // Summon Shades
            default -> { abyssalPull(); duration = 70; }                      // Abyssal Pull (phase 2)
        }
        busyUntil = tick + duration;
        nextAttack = tick + duration + (phase2 ? 25 : 50) + rnd.nextInt(20);
    }

    /** Telegraphed ground slam: red ring, then damage + knockback + Wither in radius. */
    private void slam(double radius, double dmg, int delay) {
        boss.setAware(false);
        new BukkitRunnable() {
            int i = 0;
            @Override
            public void run() {
                if (!isAlive()) { cancel(); return; }
                ring(boss.getLocation(), radius * Math.min(1.0, (i + 2.0) / delay), RED);
                i += 2;
                if (i >= delay) {
                    cancel();
                    impact(radius, dmg);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void impact(double radius, double dmg) {
        boss.setAware(true);
        Location c = boss.getLocation();
        World w = c.getWorld();
        w.spawnParticle(Particle.EXPLOSION_EMITTER, c, 1);
        w.spawnParticle(Particle.SQUID_INK, c.clone().add(0, 0.5, 0), 80, radius / 2, 0.3, radius / 2, 0.1);
        w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.6f);
        for (Player p : targets(radius + 1)) {
            double dx = p.getLocation().getX() - c.getX(), dz = p.getLocation().getZ() - c.getZ();
            if (Math.sqrt(dx * dx + dz * dz) > radius || Math.abs(p.getLocation().getY() - c.getY()) > 3) continue;
            p.damage(dmg, boss);
            Vector kb = new Vector(dx, 0, dz);
            if (kb.lengthSquared() < 1e-4) kb = new Vector(1, 0, 0);
            p.setVelocity(kb.normalize().multiply(0.9).setY(0.6));
            p.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 0));
        }
    }

    /** Three volleys of purple bolts at every nearby player. Bolts never break blocks. */
    private void bolts(List<Player> ts) {
        List<Player> list = ts.size() > 4 ? ts.subList(0, 4) : ts;
        for (int v = 0; v < 3; v++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!isAlive()) return;
                Location from = boss.getEyeLocation();
                from.getWorld().playSound(from, Sound.ENTITY_WITHER_SHOOT, 1.5f, 0.8f);
                for (Player p : list) {
                    if (!p.isOnline() || p.isDead()) continue;
                    Vector dir = p.getEyeLocation().toVector().subtract(from.toVector());
                    dir.add(new Vector((rnd.nextDouble() - .5) * .25, (rnd.nextDouble() - .5) * .15, (rnd.nextDouble() - .5) * .25));
                    bolt(from.clone(), dir);
                }
            }, v * 8L);
        }
    }

    private void bolt(Location from, Vector dir) {
        World w = from.getWorld();
        Location pos = from.clone();
        Vector step = dir.normalize().multiply(0.9);
        new BukkitRunnable() {
            int i = 0;
            @Override
            public void run() {
                pos.add(step);
                if (++i > 55 || pos.getBlock().getType().isSolid()) { cancel(); return; }
                w.spawnParticle(Particle.DUST, pos, 6, 0.1, 0.1, 0.1, 0, PURPLE);
                w.spawnParticle(Particle.SQUID_INK, pos, 1, 0, 0, 0, 0);
                for (Player p : w.getPlayers()) {
                    GameMode g = p.getGameMode();
                    if (g == GameMode.SPECTATOR || g == GameMode.CREATIVE) continue;
                    if (p.getBoundingBox().expand(0.5).contains(pos.toVector())) {
                        if (isAlive()) p.damage(7, boss); else p.damage(7);
                        p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
                        w.spawnParticle(Particle.DUST, pos, 30, 0.3, 0.3, 0.3, 0, PURPLE);
                        cancel();
                        return;
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Vanishes and reappears behind a player, then slams. */
    private void shadowStep(Player target) {
        World w = boss.getWorld();
        Location old = boss.getLocation();
        w.spawnParticle(Particle.SQUID_INK, old.clone().add(0, 2, 0), 60, 0.6, 1.2, 0.6, 0.05);
        w.playSound(old, Sound.ENTITY_ENDERMAN_TELEPORT, 2f, 0.4f);
        Vector dir = target.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        Location dest = target.getLocation().subtract(dir.clone().multiply(2.5));
        dest.setDirection(dir);
        if (dest.getBlock().getType().isSolid() || dest.clone().add(0, 1, 0).getBlock().getType().isSolid())
            dest = target.getLocation().clone();
        boss.teleport(dest);
        w.spawnParticle(Particle.SQUID_INK, dest.clone().add(0, 2, 0), 60, 0.6, 1.2, 0.6, 0.05);
        slam(4.5, 11, 12);
    }

    /** Summons short-lived Shades (vexes). */
    private void summon(Player target) {
        World w = boss.getWorld();
        long alive = w.getEntitiesByClass(Vex.class).stream()
                .filter(v -> v.getPersistentDataContainer().has(plugin.minionKey, PersistentDataType.BYTE)).count();
        if (alive >= 4) { slam(5, 10, 16); return; }
        w.playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 2f, 0.6f);
        for (int i = 0; i < 2; i++) {
            Location at = boss.getLocation().add(rnd.nextDouble() * 4 - 2, 2.5, rnd.nextDouble() * 4 - 2);
            Vex v = w.spawn(at, Vex.class, vx -> {
                vx.getPersistentDataContainer().set(plugin.minionKey, PersistentDataType.BYTE, (byte) 1);
                vx.customName(Component.text("Shade", NamedTextColor.DARK_PURPLE));
                vx.setPersistent(false);
                vx.setTarget(target);
            });
            w.spawnParticle(Particle.SQUID_INK, at, 30, 0.4, 0.4, 0.4, 0.05);
            Bukkit.getScheduler().runTaskLater(plugin, v::remove, 300L);
        }
    }

    /** Phase 2: pulls everyone in, blinds them in darkness, then slams. */
    private void abyssalPull() {
        boss.setAware(false);
        World w = boss.getWorld();
        w.playSound(boss.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 2f, 0.4f);
        new BukkitRunnable() {
            int i = 0;
            @Override
            public void run() {
                if (!isAlive()) { cancel(); return; }
                Location c = boss.getLocation();
                for (int k = 0; k < 14; k++) {
                    double a = rnd.nextDouble() * Math.PI * 2, r = 4 + rnd.nextDouble() * 12;
                    Location from = c.clone().add(Math.cos(a) * r, 0.5 + rnd.nextDouble() * 2, Math.sin(a) * r);
                    Vector toward = c.toVector().subtract(from.toVector()).normalize().multiply(0.5);
                    w.spawnParticle(Particle.SQUID_INK, from, 0, toward.getX(), toward.getY(), toward.getZ(), 1);
                }
                i += 2;
                if (i == 36) {
                    for (Player p : targets(24)) {
                        Vector pull = c.toVector().subtract(p.getLocation().toVector()).setY(0);
                        if (pull.lengthSquared() > 1e-4) p.setVelocity(pull.normalize().multiply(1.1).setY(0.35));
                        p.damage(6, boss);
                        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 120, 0));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1));
                    }
                }
                if (i >= 40) {
                    cancel();
                    boss.setAware(true);
                    slam(6, 12, 14);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    // ---------------------------------------------------------------- helpers

    private void ring(Location c, double r, Particle.DustOptions d) {
        World w = c.getWorld();
        for (int a = 0; a < 360; a += 10) {
            double x = c.getX() + Math.cos(Math.toRadians(a)) * r;
            double z = c.getZ() + Math.sin(Math.toRadians(a)) * r;
            w.spawnParticle(Particle.DUST, x, c.getY() + 0.15, z, 1, 0, 0, 0, 0, d);
        }
    }

    private List<Player> targets(double range) {
        List<Player> l = new ArrayList<>();
        for (Player p : boss.getWorld().getPlayers()) {
            GameMode g = p.getGameMode();
            if ((g == GameMode.SURVIVAL || g == GameMode.ADVENTURE) && !p.isDead()
                    && p.getLocation().distanceSquared(boss.getLocation()) <= range * range) l.add(p);
        }
        return l;
    }

    private Player nearest(double range) {
        Player best = null;
        double bd = Double.MAX_VALUE;
        for (Player p : targets(range)) {
            double d = p.getLocation().distanceSquared(boss.getLocation());
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    public void cleanup() {
        if (loop != null) { loop.cancel(); loop = null; }
        if (bar != null) bar.removeAll();
        for (BlockDisplay d : parts) d.remove();
        parts.clear();
        if (boss != null && boss.isValid()) boss.remove();
        // remove leftover minions
        if (boss != null && boss.getWorld() != null)
            for (Vex v : boss.getWorld().getEntitiesByClass(Vex.class))
                if (v.getPersistentDataContainer().has(plugin.minionKey, PersistentDataType.BYTE)) v.remove();
    }
}
