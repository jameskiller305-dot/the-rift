package dev.therift;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class TheRiftPlugin extends JavaPlugin implements Listener {

    public static final String RIFT_NAME = "the_rift";
    /** Resource-pack sound key. Put your clip at assets/therift/sounds/the_end.ogg (see README). */
    public static final String SOUND_KEY = "therift:the_end";

    private World rift;
    private final Map<UUID, Cutscene> scenes = new HashMap<>();

    @Override
    public void onEnable() {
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

        // Permanent night in The Rift only. Other worlds are untouched and keep normal time.
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            rift.setTime(18000);
            rift.setStorm(false);
        }, 0L, 10L);

        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (Cutscene c : new ArrayList<>(scenes.values())) c.abort();
        scenes.clear();
    }

    public World rift() { return rift; }

    void sceneDone(UUID id) { scenes.remove(id); }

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

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) return true;
        if (a.length == 1 && a[0].equalsIgnoreCase("enter")) {
            p.teleportAsync(riftSpawn(p.getLocation().getYaw()));
        } else if (a.length == 1 && a[0].equalsIgnoreCase("leave")) {
            p.teleportAsync(Bukkit.getWorlds().get(0).getSpawnLocation());
        } else {
            p.sendMessage("Usage: /rift <enter|leave>");
        }
        return true;
    }
}
