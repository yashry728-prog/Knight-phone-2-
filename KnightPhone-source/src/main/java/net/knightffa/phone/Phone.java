package net.knightffa.phone;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.SoundCategory;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public class Phone
extends JavaPlugin
implements Listener,
VoicechatPlugin {
    private VoicechatServerApi voice;
    private NamespacedKey key;
    private final Map<UUID, UUID> calls = new HashMap<UUID, UUID>();
    private final Map<UUID, UUID> ringing = new HashMap<UUID, UUID>();
    private final Map<UUID, UUID> camAsk = new HashMap<UUID, UUID>();
    private final Map<UUID, Cam> cams = new HashMap<UUID, Cam>();
    private final Map<UUID, Long> hurt = new HashMap<UUID, Long>();

    private final Map<UUID, BukkitTask> rings = new HashMap<UUID, BukkitTask>();

    private final Map<UUID, BossBar> bars = new HashMap<UUID, BossBar>();

    private static NamespacedKey model(String n) {
        return new NamespacedKey("knightphone", n);
    }

    private void startRing(Player target, UUID caller) {
        UUID id = target.getUniqueId();
        stopRing(id);
        int[] times = {0};
        Player from = Bukkit.getPlayer(caller);
        String name = from == null ? "?" : from.getName();
        BossBar bar = BossBar.bossBar(Component.text("\u00a7a" + name + " is calling  \u00a7fPress ").append(Component.keybind("key.quickActions")).append(Component.text(" to answer")), 1.0f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
        bars.put(id, bar);
        target.showBossBar(bar);
        rings.put(id, Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (times[0]++ >= 15) {
                ringing.remove(id, caller);
                stopRing(id);
                return;
            }
            target.playSound(target.getLocation(), "knightphone:ring", SoundCategory.PLAYERS, 1.0f, 1.0f);
        }, 0L, 40L));
    }

    private void stopRing(UUID id) {
        BukkitTask t = rings.remove(id);
        if (t != null) t.cancel();
        Player p = Bukkit.getPlayer(id);
        BossBar bar = bars.remove(id);
        if (bar != null && p != null) p.hideBossBar(bar);
        if (p != null) p.stopSound("knightphone:ring");
    }

    public void onEnable() {
        this.key = new NamespacedKey((Plugin)this, "phone");
        this.getServer().getPluginManager().registerEvents((Listener)this, (Plugin)this);
        BukkitVoicechatService svc = (BukkitVoicechatService)this.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (svc != null) {
            svc.registerPlugin((VoicechatPlugin)this);
        }
    }

    public void onDisable() {
        new ArrayList<UUID>(this.cams.keySet()).forEach(this::stopCam);
    }

    public String getPluginId() {
        return "knightphone";
    }

    public void initialize(VoicechatApi api) {
    }

    public void registerEvents(EventRegistration reg) {
        reg.registerEvent(VoicechatServerStartedEvent.class, e -> {
            this.voice = e.getVoicechat();
        });
    }

    private void msg(Player p, String s) {
        p.sendMessage("\u00a7b[Phone] \u00a7f" + s);
    }

    private ItemStack phone() {
        ItemStack i = new ItemStack(Material.RECOVERY_COMPASS);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName("\u00a7b\u00a7lKnight Phone");
        m.setItemModel(model("phone"));
        m.getPersistentDataContainer().set(this.key, PersistentDataType.BYTE, (byte)1);
        i.setItemMeta(m);
        return i;
    }

    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player)) {
            return true;
        }
        Player p = (Player)s;
        switch (a.length == 0 ? "" : a[0].toLowerCase()) {
            case "": {
                if (!p.hasPermission("phone.give")) break;
                p.getInventory().addItem(new ItemStack[]{this.phone()});
                break;
            }
            case "accept": {
                this.accept(p);
                break;
            }
            case "deny": {
                Player o;
                UUID from = this.ringing.remove(p.getUniqueId());
                this.stopRing(p.getUniqueId());
                Player player = o = from == null ? null : Bukkit.getPlayer((UUID)from);
                if (o == null) break;
                this.msg(o, p.getName() + " declined.");
                break;
            }
            case "hangup": {
                this.hangup(p.getUniqueId());
                break;
            }
            case "camaccept": {
                this.startCam(p);
                break;
            }
            case "camstop": {
                this.stopCam(p.getUniqueId());
            }
        }
        return true;
    }

    @EventHandler
    public void giveAlias(PlayerCommandPreprocessEvent e) {
        String cmd = e.getMessage().toLowerCase().trim();
        if (cmd.matches("/give( @s)? phone") && e.getPlayer().hasPermission("phone.give")) {
            e.setCancelled(true);
            e.getPlayer().getInventory().addItem(new ItemStack[]{this.phone()});
        }
    }

    @EventHandler
    public void use(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) {
            return;
        }
        ItemStack i = e.getItem();
        if (i == null || !i.hasItemMeta() || !i.getItemMeta().getPersistentDataContainer().has(this.key)) {
            return;
        }
        e.setCancelled(true);
        this.open(e.getPlayer());
    }

    private ItemStack button(String icon, String name) {
        ItemStack i = new ItemStack(Material.PAPER);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(name);
        m.setItemModel(model(icon));
        i.setItemMeta(m);
        return i;
    }

    private void open(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 54, Component.text("\uF801\uE000").font(Key.key("knightphone", "gui")).color(NamedTextColor.WHITE));
        if (this.calls.containsKey(p.getUniqueId())) {
            menu.inv.setItem(20, this.button("cam", "\u00a7bCamera"));
            menu.inv.setItem(24, this.button("end", "\u00a7cHang up"));
        } else if (this.ringing.containsKey(p.getUniqueId())) {
            menu.inv.setItem(20, this.button("call", "\u00a7aAccept"));
            menu.inv.setItem(24, this.button("end", "\u00a7cDecline"));
        } else {
            int slot = 0;
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (o.equals(p) || !p.canSee(o) || slot >= 54) continue;
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta m = (SkullMeta)head.getItemMeta();
                m.setOwningPlayer((OfflinePlayer)o);
                m.setDisplayName("\u00a7aCall " + o.getName());
                head.setItemMeta((ItemMeta)m);
                menu.heads.put(slot, o.getUniqueId());
                menu.inv.setItem(slot++, head);
            }
        }
        p.openInventory(menu.inv);
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        Player o;
        InventoryHolder inventoryHolder = e.getView().getTopInventory().getHolder();
        if (!(inventoryHolder instanceof Menu)) {
            return;
        }
        Menu menu = (Menu)inventoryHolder;
        e.setCancelled(true);
        if (e.getClickedInventory() != menu.inv) {
            return;
        }
        Player p = (Player)e.getWhoClicked();
        UUID partner = this.calls.get(p.getUniqueId());
        if (partner != null) {
            if (e.getSlot() == 24) {
                p.closeInventory();
                this.hangup(p.getUniqueId());
            }
            if (e.getSlot() == 20) {
                p.closeInventory();
                Player o2 = Bukkit.getPlayer((UUID)partner);
                if (o2 == null) {
                    return;
                }
                this.camAsk.put(o2.getUniqueId(), p.getUniqueId());
                this.ask(o2, p.getName() + " wants to see your camera.", "/phone camaccept", null);
            }
            return;
        }
        if (this.ringing.containsKey(p.getUniqueId())) {
            if (e.getSlot() == 20) {
                p.closeInventory();
                this.accept(p);
            }
            if (e.getSlot() == 24) {
                p.closeInventory();
                p.performCommand("phone deny");
            }
            return;
        }
        UUID id = menu.heads.get(e.getSlot());
        Player player = o = id == null ? null : Bukkit.getPlayer((UUID)id);
        if (o == null) {
            return;
        }
        p.closeInventory();
        if (this.calls.containsKey(id) || this.ringing.containsKey(id)) {
            this.msg(p, "Line is busy.");
            return;
        }
        this.ringing.put(id, p.getUniqueId());
        this.msg(p, "Calling " + o.getName() + "...");
        this.startRing(o, p.getUniqueId());
    }

    private void ask(Player p, String text, String yes, String no) {
        Component c = Component.text((String)("[Phone] " + text + " ")).append(Component.text((String)"[ACCEPT]", (TextColor)NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand((String)yes)));
        if (no != null) {
            c = c.append(Component.text((String)" [DENY]", (TextColor)NamedTextColor.RED).clickEvent(ClickEvent.runCommand((String)no)));
        }
        p.sendMessage(c);
    }

    private void accept(Player p) {
        VoicechatConnection b;
        Player o;
        UUID from = this.ringing.remove(p.getUniqueId());
        this.stopRing(p.getUniqueId());
        Player player = o = from == null ? null : Bukkit.getPlayer((UUID)from);
        if (o == null || this.calls.containsKey(from) || this.calls.containsKey(p.getUniqueId())) {
            return;
        }
        VoicechatConnection a = this.voice == null ? null : this.voice.getConnectionOf(p.getUniqueId());
        VoicechatConnection voicechatConnection = b = this.voice == null ? null : this.voice.getConnectionOf(from);
        if (a == null || b == null || !a.isInstalled() || !b.isInstalled()) {
            this.msg(p, "Both players need the Simple Voice Chat mod.");
            this.msg(o, "Both players need the Simple Voice Chat mod.");
            return;
        }
        Group g = this.voice.groupBuilder().setName("call-" + o.getName()).setPersistent(false).setHidden(true).setType(Group.Type.NORMAL).build();
        a.setGroup(g);
        b.setGroup(g);
        this.calls.put(p.getUniqueId(), from);
        this.calls.put(from, p.getUniqueId());
        this.msg(p, "Connected. Right-click the phone for camera / hang up.");
        this.msg(o, "Connected. Right-click the phone for camera / hang up.");
    }

    private void hangup(UUID id) {
        UUID other = this.calls.remove(id);
        if (other == null) {
            return;
        }
        this.calls.remove(other);
        for (UUID u : List.of(id, other)) {
            Player p;
            VoicechatConnection c;
            this.stopCam(u);
            VoicechatConnection voicechatConnection = c = this.voice == null ? null : this.voice.getConnectionOf(u);
            if (c != null) {
                c.setGroup(null);
            }
            if ((p = Bukkit.getPlayer((UUID)u)) == null) continue;
            this.msg(p, "Call ended.");
        }
    }

    private void startCam(Player target) {
        Player v;
        UUID vid = this.camAsk.remove(target.getUniqueId());
        Player player = v = vid == null ? null : Bukkit.getPlayer((UUID)vid);
        if (v == null || !target.getUniqueId().equals(this.calls.get(vid)) || this.cams.containsKey(vid)) {
            return;
        }
        if (this.cams.containsKey(target.getUniqueId())) {
            return;
        }
        if (System.currentTimeMillis() - this.hurt.getOrDefault(vid, 0L) < 15000L) {
            this.msg(v, "No camera during combat.");
            return;
        }
        this.cams.put(vid, new Cam(target.getUniqueId(), v.getLocation(), v.getGameMode()));
        v.setGameMode(GameMode.SPECTATOR);
        v.teleport(target.getLocation());
        v.setSpectatorTarget((Entity)target);
        this.msg(v, "Camera on. Press SNEAK to exit.");
    }

    private void stopCam(UUID viewer) {
        Cam cam = this.cams.remove(viewer);
        Player v = Bukkit.getPlayer((UUID)viewer);
        if (cam == null || v == null) {
            return;
        }
        v.setSpectatorTarget(null);
        v.teleport(cam.from());
        v.setGameMode(cam.mode());
    }

    private void stopWatching(UUID target) {
        new HashMap<UUID, Cam>(this.cams).forEach((v, c) -> {
            if (c.target().equals(target)) {
                this.stopCam((UUID)v);
            }
        });
    }

    @EventHandler
    public void unspectate(PlayerStopSpectatingEntityEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (this.cams.containsKey(id)) {
            Bukkit.getScheduler().runTask((Plugin)this, () -> this.stopCam(id));
        }
    }

    @EventHandler
    public void damage(EntityDamageByEntityEvent e) {
        Entity entity = e.getEntity();
        if (entity instanceof Player) {
            Player p = (Player)entity;
            this.hurt.put(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void death(PlayerDeathEvent e) {
        this.stopWatching(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void world(PlayerChangedWorldEvent e) {
        this.stopWatching(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        this.stopCam(id);
        this.stopWatching(id);
        this.hangup(id);
        this.ringing.remove(id);
        this.stopRing(id);
        new HashMap<UUID, UUID>(this.ringing).forEach((target, caller) -> {
            if (caller.equals(id)) {
                this.ringing.remove(target);
                this.stopRing(target);
            }
        });
        this.camAsk.remove(id);
    }

    static class Menu
    implements InventoryHolder {
        Inventory inv;
        final Map<Integer, UUID> heads = new HashMap<Integer, UUID>();

        Menu() {
        }

        public Inventory getInventory() {
            return this.inv;
        }
    }

    record Cam(UUID target, Location from, GameMode mode) {
    }
}
