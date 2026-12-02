package dev.therift;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class TheRiftPlugin extends JavaPlugin implements Listener {

    public static final String RIFT_NAME = "the_rift";
    /** Resource-pack sound key. Put your clip at assets/therift/sounds/the_end.ogg (see README). */
    public static final String SOUND_KEY = "therift:the_end";

    private World rift;
    private final Map<UUID, Cutscene> scenes = new HashMap<>();

    public NamespacedKey bossKey, minionKey;
    private NightshadeWeapon weapon;
    private NightshadeBoss boss;
    private long nextBossSpawn = 0;
    private int castleX, castleZ, castleBase;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        castleX = getConfig().getInt("castle.x", 150);
        castleZ = getConfig().getInt("castle.z", 150);
        castleBase = getConfig().getInt("castle.base-y", 82);
        bossKey = new NamespacedKey(this, "rift_boss");
        minionKey = new NamespacedKey(this, "rift_minion");

        rift = Bukkit.getWorld(RIFT_NAME);
        if (rift == null) {
            rift = new WorldCreator(RIFT_NAME)
                    .environment(World.Environment.NORMAL)
                    .generator(new RiftGenerator())
                    .generateStructures(false)
                    .createWorld();
        }
        if (rift == null) {
            getLogger().severe("Could not create The Rift world!");
            return;
        }
        rift.setStorm(false);
        rift.setThundering(false);

        // Build the castle once (marker block = crying obsidian at the keep's centre floor).
        if (rift.getBlockAt(castleX, castleBase - 1, castleZ).getType() != Material.CRYING_OBSIDIAN) {
            getLogger().info("Building the Nightshade castle at " + castleX + ", " + castleZ + " ...");
            Castle.build(rift, castleX, castleZ, castleBase);
            getLogger().info("Castle built.");
        }

        // Permanent night in The Rift only. Other worlds are untouched and keep normal time.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            rift.setTime(18000);
            rift.setStorm(false);
        }, 0L, 10L);

        // Boss spawns when a player steps inside the keep.
        Bukkit.getScheduler().runTaskTimer(this, this::bossCheck, 40L, 40L);

        weapon = new NightshadeWeapon(this);
        Bukkit.getPluginManager().registerEvents(weapon, this);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Cutscene c : new ArrayList<>(scenes.values())) c.abort();
        scenes.clear();
        if (boss != null) boss.cleanup();
    }

    public World rift() { return rift; }

    void sceneDone(UUID id) { scenes.remove(id); }

    // ------------------------------------------------------------------ boss

    private Location bossSpawn() {
        return new Location(rift, castleX + 0.5, castleBase, castleZ - 3.5, 0f, 0f);
    }

    private boolean inKeep(Player p) {
        if (!p.getWorld().equals(rift)) return false;
        GameMode g = p.getGameMode();
        if (g != GameMode.SURVIVAL && g != GameMode.ADVENTURE) return false;
        Location l = p.getLocation();
        return Math.abs(l.getBlockX() - castleX) <= 9 && Math.abs(l.getBlockZ() - castleZ) <= 9
                && l.getY() >= castleBase - 1 && l.getY() <= castleBase + 19;
    }

    private void bossCheck() {
        if (rift == null) return;
        if (boss != null && boss.isAlive()) return;
        if (System.currentTimeMillis() < nextBossSpawn) return;
        for (Player p : rift.getPlayers()) {
            if (inKeep(p)) {
                if (boss != null) boss.cleanup();
                boss = new NightshadeBoss(this);
                boss.spawn(bossSpawn());
                return;
            }
        }
    }

    @EventHandler
    public void onBossDeath(EntityDeathEvent e) {
        if (!e.getEntity().getPersistentDataContainer().has(bossKey, PersistentDataType.BYTE)) return;
        e.getDrops().clear();
        e.getDrops().add(weapon.create());
        e.setDroppedExp(1500);
        nextBossSpawn = System.currentTimeMillis() + getConfig().getLong("boss-respawn-minutes", 30) * 60_000L;
        Location at = e.getEntity().getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_WITHER_DEATH, 2f, 0.6f);
        for (Player p : at.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(at) < 50 * 50)
                p.showTitle(Title.title(Component.text("THE KING FALLS", NamedTextColor.DARK_PURPLE),
                        Component.text("Nightshade is yours", NamedTextColor.GRAY),
                        Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofSeconds(1))));
        }
        if (boss != null) {
            NightshadeBoss b = boss;
            Bukkit.getScheduler().runTask(this, b::cleanup);
        }
    }

    // ---------------------------------------------------------- void handling

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.VOID) return;

        // No void damage in The Rift or during the cutscene.
        if (p.getWorld().equals(rift) || scenes.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }

        // Let exactly one tick of void damage land, but never kill the player.
        if (p.getHealth() - e.getFinalDamage() <= 0) e.setCancelled(true);

        Cutscene c = new Cutscene(this, p);
        scenes.put(p.getUniqueId(), c);
        Bukkit.getScheduler().runTask(this, c::start); // starts 1 tick after the damage
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Cutscene c = scenes.remove(e.getPlayer().getUniqueId());
        if (c != null) c.abort();
    }

    /** Finds a safe (non-lava) surface spot in The Rift. */
    public Location riftSpawn(float yaw) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 60; i++) {
            int x = r.nextInt(-64, 65), z = r.nextInt(-64, 65);
            int y = rift.getHighestBlockYAt(x, z);
            Block b = rift.getBlockAt(x, y, z);
            if (b.getType().isSolid() && b.getType() != Material.BEDROCK)
                return new Location(rift, x + 0.5, y + 1, z + 0.5, yaw, 0);
        }
        return new Location(rift, 0.5, rift.getHighestBlockYAt(0, 0) + 2, 0.5, yaw, 0);
    }

    // --------------------------------------------------------------- commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("nightshade")) {
            Player target = null;
            if (a.length >= 2) target = Bukkit.getPlayer(a[1]);
            else if (s instanceof Player sp) target = sp;
            if (a.length >= 1 && a[0].equalsIgnoreCase("give") && target != null) {
                target.getInventory().addItem(weapon.create());
                s.sendMessage("Gave Nightshade to " + target.getName());
            } else {
                s.sendMessage("Usage: /nightshade give [player]");
            }
            return true;
        }

        if (!(s instanceof Player p)) return true;
        if (a.length == 1 && a[0].equalsIgnoreCase("enter")) {
            p.teleportAsync(riftSpawn(p.getLocation().getYaw()));
        } else if (a.length == 1 && a[0].equalsIgnoreCase("leave")) {
            p.teleportAsync(Bukkit.getWorlds().get(0).getSpawnLocation());
        } else if (a.length == 1 && a[0].equalsIgnoreCase("castle")) {
            p.teleportAsync(new Location(rift, castleX + 0.5, castleBase, castleZ + 30.5, 180f, 0f));
        } else if (a.length == 1 && a[0].equalsIgnoreCase("boss")) {
            nextBossSpawn = 0;
            if (boss != null) boss.cleanup();
            boss = new NightshadeBoss(this);
            boss.spawn(bossSpawn());
        } else {
            p.sendMessage("Usage: /rift <enter|leave|castle|boss>");
        }
        return true;
    }
}
