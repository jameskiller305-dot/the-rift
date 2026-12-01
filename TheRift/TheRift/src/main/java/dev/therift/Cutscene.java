package dev.therift;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.time.Duration;
import java.util.Random;

/**
 * 11 second cinematic (matches the 00:58-01:09 song clip = 220 ticks).
 *  0-10   box 1 fades in      "You: is this... the end?"  (typewriter, then holds)
 *  80-90  box 1 fades out
 *  92-102 box 2 fades in      "???: come to my dimension and you will live"
 *  210-220 box 2 fades out (3s after it finished typing) -> teleport to The Rift
 */
public final class Cutscene extends BukkitRunnable {

    private static final int TOTAL = 222;
    private static final int FADE = 10;

    private final TheRiftPlugin plugin;
    private final Player p;
    private final Random rnd = new Random();
    private int t = 0;
    private boolean done = false;
    private float oldWalk;
    private Location stage;
    private Box one, two;

    public Cutscene(TheRiftPlugin plugin, Player p) {
        this.plugin = plugin;
        this.p = p;
    }

    public void start() {
        if (!p.isOnline()) { plugin.sceneDone(p.getUniqueId()); return; }
        World w = p.getWorld();

        // Move to a "stage" in the void that is above the kill line, so display entities survive.
        Location l = p.getLocation();
        stage = new Location(w, l.getX(), w.getMinHeight() - 20, l.getZ(), l.getYaw(), l.getPitch());
        p.teleport(stage);
        p.setFallDistance(0);
        p.setGravity(false);
        p.setVelocity(new Vector(0, 0, 0));
        oldWalk = p.getWalkSpeed();
        p.setWalkSpeed(0f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, TOTAL + 60, 0, false, false, false));

        // Song (supplied through a resource pack)
        p.stopSound(SoundCategory.MUSIC);
        p.playSound(p.getLocation(), TheRiftPlugin.SOUND_KEY, SoundCategory.MASTER, 1f, 1f);

        // Portrait = the player's own skin
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        meta.setOwningPlayer(p);
        head.setItemMeta(meta);

        one = new Box("* You: is this... the end?", head, 0, 10, 80);
        two = new Box("* ???: come to my dimension\n  and you will live.",
                new ItemStack(Material.WITHER_SKELETON_SKULL), 92, 102, 210);

        runTaskTimer(plugin, 0L, 1L);
    }

    @Override
    public void run() {
        if (!p.isOnline() || p.isDead()) { abort(); return; }

        p.setVelocity(new Vector(0, 0, 0));

        // camera basis
        Location eye = p.getEyeLocation();
        Vector f = eye.getDirection().normalize();
        Vector right = f.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1e-4) right = new Vector(1, 0, 0);
        right.normalize();
        Vector up = right.clone().crossProduct(f).normalize();

        one.update(eye, f, right, up);
        two.update(eye, f, right, up);

        // rushing "falling" streaks
        Location pl = p.getLocation();
        for (int i = 0; i < 4; i++) {
            double x = pl.getX() + (rnd.nextDouble() - 0.5) * 14;
            double z = pl.getZ() + (rnd.nextDouble() - 0.5) * 14;
            double y = pl.getY() - 6 - rnd.nextDouble() * 6;
            p.spawnParticle(Particle.END_ROD, x, y, z, 0, 0, 1, 0, 0.9);
        }
        if (t % 6 == 0) p.spawnParticle(Particle.REVERSE_PORTAL, pl, 12, 3, 2, 3, 0.1);

        if (++t >= TOTAL) finish();
    }

    private void finish() {
        if (done) return;
        cancel();
        cleanup(false);
        Location dest = plugin.riftSpawn(p.getLocation().getYaw());
        p.teleportAsync(dest).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
            plugin.sceneDone(p.getUniqueId());
            if (!p.isOnline()) return;
            p.setFallDistance(0);
            p.showTitle(Title.title(
                    Component.text("THE RIFT", NamedTextColor.DARK_PURPLE),
                    Component.text("you are not alone", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ofMillis(800), Duration.ofSeconds(3), Duration.ofSeconds(2))));
        }));
    }

    public void abort() {
        if (done) return;
        cancel();
        cleanup(true);
        plugin.sceneDone(p.getUniqueId());
    }

    private void cleanup(boolean removeEffects) {
        if (done) return;
        done = true;
        if (one != null) one.remove();
        if (two != null) two.remove();
        p.setGravity(true);
        p.setWalkSpeed(oldWalk);
        p.stopSound(TheRiftPlugin.SOUND_KEY, SoundCategory.MASTER);
        if (removeEffects) p.removePotionEffect(PotionEffectType.DARKNESS);
    }

    /** One undertale-style dialogue box, rendered in front of the player's camera at the bottom of the screen. */
    private final class Box {
        final String text;
        final int fadeInStart, typeStart, fadeOutStart;
        final TextDisplay border, body;
        final ItemDisplay icon;
        boolean shown = true;
        final float s = 0.4f;           // text scale
        final double dist = 1.5, dy = -0.72, bodyDx = 0.2;
        final double width;

        Box(String text, ItemStack iconItem, int fadeInStart, int typeStart, int fadeOutStart) {
            this.text = text;
            this.fadeInStart = fadeInStart;
            this.typeStart = typeStart;
            this.fadeOutStart = fadeOutStart;
            int maxLen = 0;
            for (String line : text.split("\n")) maxLen = Math.max(maxLen, line.length());
            this.width = (maxLen * 6 + 10) * 0.025 * s;

            Location at = stage.clone();
            World w = at.getWorld();
            border = w.spawn(at, TextDisplay.class, d -> setup(d, Color.WHITE, 1.07f, 1.3f));
            body = w.spawn(at, TextDisplay.class, d -> setup(d, Color.BLACK, 1f, 1f));
            icon = w.spawn(at, ItemDisplay.class, d -> {
                d.setVisibleByDefault(false);
                d.setPersistent(false);
                d.setItemStack(iconItem);
                d.setBillboard(Display.Billboard.CENTER);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(1);
            });
            // everything starts hidden; update() reveals for this player only
            p.hideEntity(plugin, border); p.hideEntity(plugin, body); p.hideEntity(plugin, icon);
            shown = false;
        }

        private void setup(TextDisplay d, Color bg, float sx, float sy) {
            d.setVisibleByDefault(false);
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.LEFT);
            d.setShadowed(false);
            d.setSeeThrough(false);
            d.setLineWidth(2000);
            d.setBackgroundColor(Color.fromARGB(0, bg.getRed(), bg.getGreen(), bg.getBlue()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(1);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(s * sx, s * sy, s), new AxisAngle4f()));
        }

        int alpha() {
            if (t < fadeInStart) return 0;
            if (t < fadeInStart + FADE) return (int) (255.0 * (t - fadeInStart) / FADE);
            if (t < fadeOutStart) return 255;
            if (t < fadeOutStart + FADE) return (int) (255.0 * (1 - (double) (t - fadeOutStart) / FADE));
            return 0;
        }

        void update(Location eye, Vector f, Vector right, Vector up) {
            int a = alpha();
            boolean should = a >= 8;
            if (should != shown) {
                shown = should;
                if (should) { p.showEntity(plugin, border); p.showEntity(plugin, body); p.showEntity(plugin, icon); }
                else { p.hideEntity(plugin, border); p.hideEntity(plugin, body); p.hideEntity(plugin, icon); }
            }
            if (!should) return;

            Location base = eye.clone().add(f.clone().multiply(dist)).add(up.clone().multiply(dy));
            body.teleport(base.clone().add(right.clone().multiply(bodyDx)));
            border.teleport(base.clone().add(right.clone().multiply(bodyDx)).add(f.clone().multiply(0.004)));
            icon.teleport(base.clone().add(right.clone().multiply(bodyDx - width / 2 - 0.2)));

            // typewriter: unrevealed characters are black-on-black so the box keeps its full size
            int n = Math.max(0, Math.min(text.length(), t - typeStart));
            body.text(Component.text(text.substring(0, n), NamedTextColor.WHITE)
                    .append(Component.text(text.substring(n), TextColor.color(0x000000))));
            border.text(Component.text(text, NamedTextColor.WHITE));

            byte op = (byte) a;
            body.setTextOpacity(op);
            border.setTextOpacity(op);
            body.setBackgroundColor(Color.fromARGB(a, 0, 0, 0));
            border.setBackgroundColor(Color.fromARGB(a, 255, 255, 255));

            float k = 0.3f * a / 255f;
            icon.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                    new Vector3f(k, k, k), new AxisAngle4f()));
        }

        void remove() {
            border.remove(); body.remove(); icon.remove();
        }
    }
}
