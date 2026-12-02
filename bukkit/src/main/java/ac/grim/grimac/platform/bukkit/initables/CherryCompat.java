package ac.grim.grimac.platform.bukkit.initables;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.platform.bukkit.GrimACBukkitLoaderPlugin;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.LogUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerVelocityEvent;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CherryCraft compatibility layer.
 *
 * <p>Grim predicts movement from what the client should do. Plugins that push players around
 * (CherryItems velocity/dash perks, CCDungeons gate pushes, MythicMobs throw/leap skills, Wind
 * Burst/Lunge undo, piñata knockback, GSit crawl and poses) can make the client do something
 * Grim can't model, which shows up as Simulation/Knockback flags and rubber-banding. This gives
 * the player a short exemption window whenever that happens:
 *
 * <ul>
 *   <li>Any {@link PlayerVelocityEvent} that isn't plain hit knockback (no damage taken this tick,
 *       or damage from a cause other than a melee/projectile hit).</li>
 *   <li>GSit crawl/pose: held for as long as it lasts, plus a short tail when it ends.
 *       Hooked by reflection so Grim still loads without GSit.</li>
 * </ul>
 *
 * Config (Grim config.yml, all optional): {@code cherrycraft.velocity-exempt-ms} (default 1500),
 * {@code cherrycraft.gsit-exempt-ms} (tail after crawl/pose, default 1000),
 * {@code cherrycraft.debug} (log each window to console, default false).
 */
public class CherryCompat implements StartableInitable, Listener {

    /** Server tick of the last melee/projectile hit taken, per player. */
    private final Map<UUID, Integer> lastHitTick = new ConcurrentHashMap<>();

    private int velocityMs() {
        return GrimAPI.INSTANCE.getConfigManager().getConfig().getIntElse("cherrycraft.velocity-exempt-ms", 1500);
    }

    private int gsitMs() {
        return GrimAPI.INSTANCE.getConfigManager().getConfig().getIntElse("cherrycraft.gsit-exempt-ms", 1000);
    }

    private boolean debug() {
        return GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("cherrycraft.debug", false);
    }

    @Override
    public void start() {
        GrimACBukkitLoaderPlugin plugin = GrimACBukkitLoaderPlugin.LOADER;

        hook(plugin, "PlayerVelocityEvent", PlayerVelocityEvent.class, EventPriority.MONITOR, e -> onVelocity((PlayerVelocityEvent) e));
        hook(plugin, "EntityDamageByEntityEvent", EntityDamageByEntityEvent.class, EventPriority.MONITOR, e -> onHit((EntityDamageByEntityEvent) e));
        hook(plugin, "PlayerQuitEvent", PlayerQuitEvent.class, EventPriority.MONITOR, e -> lastHitTick.remove(((PlayerQuitEvent) e).getPlayer().getUniqueId()));

        if (Bukkit.getPluginManager().getPlugin("GSit") != null) {
            int hooked = 0;
            hooked += gsit(plugin, "PlayerCrawlEvent", true);
            hooked += gsit(plugin, "PlayerStopCrawlEvent", false);
            hooked += gsit(plugin, "PlayerPoseEvent", true);
            hooked += gsit(plugin, "PlayerStopPoseEvent", false);
            LogUtil.info("CherryCraft compat: hooked " + hooked + "/4 GSit events");
        }
        LogUtil.info("CherryCraft compat enabled (velocity window " + velocityMs() + "ms)");
    }

    private void hook(GrimACBukkitLoaderPlugin plugin, String name, Class<? extends Event> type, EventPriority priority, java.util.function.Consumer<Event> handler) {
        Bukkit.getPluginManager().registerEvent(type, this, priority, (l, e) -> {
            if (type.isInstance(e)) handler.accept(e);
        }, plugin, true);
    }

    private void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        EntityDamageEvent.DamageCause c = e.getCause();
        if (c == EntityDamageEvent.DamageCause.ENTITY_ATTACK || c == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
                || c == EntityDamageEvent.DamageCause.PROJECTILE) {
            lastHitTick.put(p.getUniqueId(), Bukkit.getCurrentTick());
        }
    }

    private void onVelocity(PlayerVelocityEvent e) {
        Player p = e.getPlayer();
        Integer hit = lastHitTick.get(p.getUniqueId());
        if (hit != null && hit == Bukkit.getCurrentTick()) return; // vanilla hit knockback: Grim checks it normally
        exempt(p, velocityMs(), "velocity");
    }

    @SuppressWarnings("unchecked")
    private int gsit(GrimACBukkitLoaderPlugin plugin, String event, boolean start) {
        try {
            Class<? extends Event> type = (Class<? extends Event>) Class.forName("dev.geco.gsit.api.event." + event);
            Method getter = findPlayerGetter(type);
            if (getter == null) {
                LogUtil.warn("CherryCraft compat: no player getter on GSit " + event);
                return 0;
            }
            Bukkit.getPluginManager().registerEvent(type, this, EventPriority.MONITOR, (l, e) -> {
                if (!type.isInstance(e)) return;
                try {
                    Object o = getter.invoke(e);
                    if (!(o instanceof Player p)) return;
                    GrimPlayer gp = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(p.getUniqueId());
                    if (gp == null) return;
                    if (start) {
                        gp.cherryExemptHold = true;
                        if (debug()) LogUtil.info("[cherry] hold " + p.getName() + " (" + event + ")");
                    } else {
                        gp.cherryExemptHold = false;
                        gp.cherryExempt(gsitMs(), "gsit");
                        if (debug()) LogUtil.info("[cherry] release " + p.getName() + " (" + event + ")");
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }, plugin, true);
            return 1;
        } catch (ClassNotFoundException ex) {
            return 0;
        }
    }

    private static Method findPlayerGetter(Class<?> type) {
        for (String name : new String[]{"getPlayer", "getEntity"}) {
            try {
                Method m = type.getMethod(name);
                if (Entity.class.isAssignableFrom(m.getReturnType()) || m.getReturnType().isAssignableFrom(Player.class)) return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private void exempt(Player p, int ms, String reason) {
        if (ms <= 0) return;
        GrimPlayer gp = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(p.getUniqueId());
        if (gp == null) return;
        gp.cherryExempt(ms, reason);
        if (debug()) LogUtil.info("[cherry] exempt " + p.getName() + " " + ms + "ms (" + reason + ")");
    }

    public void stop() {
        HandlerList.unregisterAll(this);
    }
}
