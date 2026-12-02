package dev.therift;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * Nightshade - netherite sword.
 *  Shadowstrike (right click, 18s)  | Nightfall ultimate (press F / swap-hands, needs 15 player hits, 90s)
 *  Poisoned Touch passive (every 4th hit)
 */
public final class NightshadeWeapon implements Listener {

    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(88, 0, 140), 1.6f);
    private static final int ULT_HITS = 15;

    private final TheRiftPlugin plugin;
    private final NamespacedKey key;
    private final Map<UUID, Long> dashCd = new HashMap<>();
    private final Map<UUID, Long> ultCd = new HashMap<>();
    private final Map<UUID, Integer> hitCount = new HashMap<>();
    private final Map<UUID, Integer> charge = new HashMap<>();
    /** players currently dealing ability damage (so it doesn't count as a normal sword hit) */
    private final Set<UUID> internal = new HashSet<>();

    public NightshadeWeapon(TheRiftPlugin plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "nightshade");
    }

    // ------------------------------------------------------------------ item

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta m = item.getItemMeta();
        m.displayName(Component.text("Nightshade", TextColor.color(0x7B2FBE))
                .decoration(TextDecoration.ITALIC, false).decorate(TextDecoration.BOLD));
        m.lore(List.of(
                line("Darkness, poison and shadow.", NamedTextColor.DARK_GRAY),
                Component.empty(),
                line("Right-click: Shadowstrike", NamedTextColor.LIGHT_PURPLE),
                line("  Dash forward; hitting an enemy deals bonus", NamedTextColor.GRAY),
                line("  damage and inflicts Wither I. (18s)", NamedTextColor.GRAY),
                line("F (swap hands): Nightfall", NamedTextColor.LIGHT_PURPLE),
                line("  Wave of darkness, 12 blocks. Needs 15 player hits. (90s)", NamedTextColor.GRAY),
                line("Passive: Poisoned Touch", NamedTextColor.LIGHT_PURPLE),
                line("  Every 4th hit poisons (or +1 heart if poisoned).", NamedTextColor.GRAY)));
        m.setEnchantmentGlintOverride(true);
        m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(m);
        return item;
    }

    private static Component line(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    public boolean isNightshade(ItemStack it) {
        if (it == null || it.getType() != Material.NETHERITE_SWORD || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    // ------------------------------------------------------- passive + charge

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (internal.contains(p.getUniqueId())) return;
        if (!isNightshade(p.getInventory().getItemInMainHand())) return;
        if (!(e.getEntity() instanceof LivingEntity target)) return;
        UUID id = p.getUniqueId();

        // Poisoned Touch: every 4th hit
        int c = hitCount.merge(id, 1, Integer::sum);
        if (c >= 4) {
            hitCount.put(id, 0);
            if (target.hasPotionEffect(PotionEffectType.POISON)) {
                e.setDamage(e.getDamage() + 2.0); // +1 heart instead
            } else {
                target.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0));
            }
            Location l = target.getLocation().add(0, target.getHeight() / 2, 0);
            target.getWorld().spawnParticle(Particle.DUST, l, 25, 0.4, 0.5, 0.4, 0, PURPLE);
        }

        // Nightfall charge: hits on players
        if (target instanceof Player) {
            int ch = Math.min(ULT_HITS, charge.getOrDefault(id, 0) + 1);
            charge.put(id, ch);
            if (ch >= ULT_HITS) p.sendActionBar(Component.text("Nightfall READY - press F", NamedTextColor.LIGHT_PURPLE));
            else p.sendActionBar(Component.text("Nightfall charge " + ch + "/" + ULT_HITS, NamedTextColor.DARK_PURPLE));
        }
    }

    // ------------------------------------------------------------ Shadowstrike

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block cb = e.getClickedBlock();
        if (cb != null && cb.getType().isInteractable() && !e.getPlayer().isSneaking()) return;
        Player p = e.getPlayer();
        if (!isNightshade(p.getInventory().getItemInMainHand())) return;
        shadowstrike(p);
    }

    private void shadowstrike(Player p) {
        long now = System.currentTimeMillis();
        Long until = dashCd.get(p.getUniqueId());
        if (until != null && until > now) {
            p.sendActionBar(Component.text("Shadowstrike: " + ((until - now) / 1000 + 1) + "s", NamedTextColor.GRAY));
            return;
        }
        dashCd.put(p.getUniqueId(), now + 18_000);

        World w = p.getWorld();
        Location start = p.getLocation().add(0, 1, 0);
        w.spawnParticle(Particle.LARGE_SMOKE, start, 40, 0.4, 0.6, 0.4, 0.05);
        w.spawnParticle(Particle.SQUID_INK, start, 20, 0.4, 0.6, 0.4, 0.05);
        w.playSound(start, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.6f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 14, 0, false, false, false));

        Vector dir = p.getLocation().getDirection().normalize();
        new BukkitRunnable() {
            int i = 0;
            boolean hit = false;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || i >= 6) { cancel(); return; }
                p.setVelocity(dir.clone().multiply(1.3));
                p.setFallDistance(0);
                Location l = p.getLocation().add(0, 1, 0);
                w.spawnParticle(Particle.LARGE_SMOKE, l, 8, 0.3, 0.4, 0.3, 0.01);
                w.spawnParticle(Particle.SQUID_INK, l, 4, 0.2, 0.3, 0.2, 0.02);
                if (!hit) {
                    for (Entity en : p.getNearbyEntities(1.6, 1.6, 1.6)) {
                        if (!validEnemy(p, en)) continue;
                        hit = true;
                        LivingEntity le = (LivingEntity) en;
                        internal.add(p.getUniqueId());
                        try { le.damage(6.0, p); } finally { internal.remove(p.getUniqueId()); }
                        le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 0));
                        w.spawnParticle(Particle.DUST, le.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0, PURPLE);
                        w.playSound(le.getLocation(), Sound.ENTITY_WITHER_HURT, 1f, 0.7f);
                        break;
                    }
                }
                i++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ---------------------------------------------------------------- Nightfall

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (!isNightshade(e.getOffHandItem())) return; // the item that was in the main hand
        e.setCancelled(true);
        nightfall(e.getPlayer());
    }

    private void nightfall(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        int ch = charge.getOrDefault(id, 0);
        Long until = ultCd.get(id);
        if (until != null && until > now) {
            p.sendActionBar(Component.text("Nightfall cooldown: " + ((until - now) / 1000 + 1) + "s", NamedTextColor.GRAY));
            return;
        }
        if (ch < ULT_HITS) {
            p.sendActionBar(Component.text("Nightfall charge " + ch + "/" + ULT_HITS, NamedTextColor.DARK_PURPLE));
            return;
        }
        charge.put(id, 0);
        ultCd.put(id, now + 90_000);

        World w = p.getWorld();
        Location c = p.getLocation();
        w.playSound(c, Sound.ENTITY_WITHER_SPAWN, 0.8f, 0.5f);

        // expanding wave
        new BukkitRunnable() {
            int r = 0;
            @Override
            public void run() {
                r++;
                double rad = r * 1.2;
                for (int a = 0; a < 360; a += 8) {
                    double x = c.getX() + Math.cos(Math.toRadians(a)) * rad;
                    double z = c.getZ() + Math.sin(Math.toRadians(a)) * rad;
                    Location l = new Location(w, x, c.getY() + 0.3, z);
                    w.spawnParticle(Particle.DUST, l, 2, 0.1, 0.2, 0.1, 0, PURPLE);
                    w.spawnParticle(Particle.SQUID_INK, l, 1, 0.1, 0.4, 0.1, 0.02);
                }
                if (r >= 10) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);

        // effects on enemies within 12 blocks
        List<LivingEntity> affected = new ArrayList<>();
        for (Entity en : w.getNearbyEntities(c, 12, 12, 12)) {
            if (!validEnemy(p, en)) continue;
            if (en.getLocation().distance(c) > 12) continue;
            LivingEntity le = (LivingEntity) en;
            le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 80, 0));
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
            le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 80, 1));
            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, false, false, false));
            affected.add(le);
        }
        // reveal with dark purple particles for 4s
        new BukkitRunnable() {
            int t = 0;
            @Override
            public void run() {
                for (LivingEntity le : affected) {
                    if (!le.isValid()) continue;
                    le.getWorld().spawnParticle(Particle.DUST, le.getLocation().add(0, le.getHeight() / 2, 0),
                            12, 0.4, le.getHeight() / 2, 0.4, 0, PURPLE);
                }
                t += 5;
                if (t >= 80) cancel();
            }
        }.runTaskTimer(plugin, 0L, 5L);

        // user buffs, 6s
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 120, 1));
        p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 120, 0));
    }

    // ---------------------------------------------------------------- helpers

    private boolean validEnemy(Player user, Entity en) {
        if (!(en instanceof LivingEntity) || en instanceof ArmorStand || en.equals(user)) return false;
        if (en instanceof Player pl && (pl.getGameMode() == GameMode.SPECTATOR || pl.getGameMode() == GameMode.CREATIVE)) return false;
        return !en.isDead();
    }
}
