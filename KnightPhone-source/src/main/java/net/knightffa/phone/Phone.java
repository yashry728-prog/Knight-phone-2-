package net.knightffa.phone;

import org.bukkit.event.player.PlayerToggleSneakEvent;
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
import java.util.HashSet;
import java.util.Set;
import org.bukkit.Location;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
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
            if (!silent.contains(id)) target.playSound(target.getLocation(), "knightphone:ring", SoundCategory.PLAYERS, 1.0f, 1.0f);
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
        if (this.ringing.containsKey(e.getPlayer().getUniqueId())) {
            this.accept(e.getPlayer());
            return;
        }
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

    private final Set<UUID> silent = new HashSet<UUID>();

    private static String shift(int px) {
        StringBuilder b = new StringBuilder();
        for (int i = 8; i >= 0; i--) {
            while (px >= (1 << i)) {
                b.append((char) (0xF800 + i));
                px -= 1 << i;
            }
        }
        return b.toString();
    }

    private static int width(String s) {
        int w = 0;
        for (char c : s.toCharArray()) {
            w += c == 'i' ? 2 : c == 'l' ? 3 : c == 't' || c == 'I' ? 4 : c == 'f' || c == 'k' ? 5 : 6;
        }
        return w;
    }

    private static Component screen(String glyph) {
        return Component.text("\uF803" + glyph).font(Key.key("knightphone", "gui")).color(NamedTextColor.WHITE);
    }

    private void fill(Menu menu, int slot, int columns, int rows, String name) {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                menu.inv.setItem(slot + r * 9 + c, this.button("blank", name));
            }
        }
    }

    private void open(Player p) {
        Menu menu = new Menu();
        if (this.calls.containsKey(p.getUniqueId())) {
            menu.screen = 2;
            menu.inv = Bukkit.createInventory(menu, 54, screen("\uE002"));
            menu.inv.setItem(20, this.button("cam", "\u00a7bCamera"));
            menu.inv.setItem(24, this.button("end", "\u00a7cHang up"));
        } else {
            menu.screen = 0;
            menu.inv = Bukkit.createInventory(menu, 54, screen("\uE000"));
            this.fill(menu, 1, 2, 2, "\u00a7aPhone");
            this.fill(menu, 6, 2, 2, "\u00a7bCamera");
            this.fill(menu, 28, 2, 2, "\u00a76Map");
            this.fill(menu, 33, 2, 2, this.silent.contains(p.getUniqueId()) ? "\u00a7dSilent: ON" : "\u00a7dSilent: OFF");
        }
        p.openInventory(menu.inv);
    }

    private void contacts(Player p, int page) {
        List<Player> list = new ArrayList<Player>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.equals(p) && p.canSee(o)) {
                list.add(o);
            }
        }
        int last = Math.max(0, (list.size() - 1) / 5);
        page = Math.max(0, Math.min(page, last));
        Component title = screen("\uE001");
        int cursor = 177;
        List<Player> shown = list.subList(page * 5, Math.min(list.size(), page * 5 + 5));
        for (int i = 0; i < shown.size(); i++) {
            String name = shown.get(i).getName();
            title = title.append(Component.text(shift(cursor - 30)).font(Key.key("knightphone", "gui")))
                    .append(Component.text(name).font(Key.key("knightphone", "row" + (i + 1))).color(NamedTextColor.WHITE));
            cursor = 30 + width(name);
        }
        Menu menu = new Menu();
        menu.screen = 1;
        menu.page = page;
        menu.inv = Bukkit.createInventory(menu, 54, Component.empty().append(title));
        for (int i = 0; i < shown.size(); i++) {
            Player o = shown.get(i);
            int slot = (i + 1) * 9;
            this.fill(menu, slot, 9, 1, "\u00a7aCall " + o.getName());
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta m = (SkullMeta) head.getItemMeta();
            m.setOwningPlayer(o);
            m.setDisplayName("\u00a7aCall " + o.getName());
            head.setItemMeta(m);
            menu.inv.setItem(slot, head);
            for (int c = 0; c < 9; c++) {
                menu.heads.put(slot + c, o.getUniqueId());
            }
        }
        this.fill(menu, 0, 1, 1, page > 0 ? "\u00a7fPrevious page" : "\u00a7fBack");
        if (page < last) {
            this.fill(menu, 8, 1, 1, "\u00a7fNext page");
        }
        p.openInventory(menu.inv);
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu)) {
            return;
        }
        Menu menu = (Menu) e.getView().getTopInventory().getHolder();
        e.setCancelled(true);
        if (e.getClickedInventory() != menu.inv) {
            return;
        }
        Player p = (Player) e.getWhoClicked();
        int slot = e.getSlot();
        int row = slot / 9;
        int col = slot % 9;
        Bukkit.getScheduler().runTask(this, () -> this.press(p, menu, slot, row, col));
    }

    private void press(Player p, Menu menu, int slot, int row, int col) {
        if (p.getOpenInventory().getTopInventory().getHolder() != menu) {
            return;
        }
        UUID id = p.getUniqueId();
        UUID partner = this.calls.get(id);
        if (menu.screen == 2) {
            if (partner == null) {
                p.closeInventory();
            } else if (slot == 24) {
                p.closeInventory();
                this.hangup(id);
            } else if (slot == 20) {
                p.closeInventory();
                Player other = Bukkit.getPlayer(partner);
                if (other != null) {
                    this.camAsk.put(partner, id);
                    this.ask(other, p.getName() + " wants to see your camera.", "/phone camaccept", null);
                }
            }
        } else if (menu.screen == 0) {
            boolean left = col == 1 || col == 2;
            boolean right = col == 6 || col == 7;
            boolean top = row <= 1;
            boolean bottom = row == 3 || row == 4;
            if (left && top) {
                this.contacts(p, 0);
            } else if (right && top) {
                this.msg(p, "Call someone first to use the camera.");
            } else if (left && bottom) {
                Location at = p.getLocation();
                this.msg(p, "You are at X " + at.getBlockX() + "  Y " + at.getBlockY() + "  Z " + at.getBlockZ());
            } else if (right && bottom) {
                if (!this.silent.remove(id)) {
                    this.silent.add(id);
                }
                this.open(p);
            }
        } else {
            if (slot == 0) {
                if (menu.page > 0) {
                    this.contacts(p, menu.page - 1);
                } else {
                    this.open(p);
                }
            } else if (slot == 8) {
                this.contacts(p, menu.page + 1);
            } else if (menu.heads.containsKey(slot)) {
                this.call(p, menu.heads.get(slot));
            }
        }
    }

    private void call(Player p, UUID id) {
        Player o = Bukkit.getPlayer(id);
        if (o == null) {
            return;
        }
        p.closeInventory();
        if (this.calls.containsKey(id) || this.ringing.containsKey(id) || this.calls.containsKey(p.getUniqueId())) {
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

    private boolean lookThrough(Player viewer, Player target) {
        try {
            Object entity = target.getClass().getMethod("getHandle").invoke(target);
            Object packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSetCameraPacket")
                    .getConstructor(Class.forName("net.minecraft.world.entity.Entity")).newInstance(entity);
            Object handle = viewer.getClass().getMethod("getHandle").invoke(viewer);
            Object connection = handle.getClass().getField("connection").get(handle);
            connection.getClass().getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"))
                    .invoke(connection, packet);
            return true;
        } catch (ReflectiveOperationException ex) {
            getLogger().warning("Camera failed: " + ex);
            return false;
        }
    }

    private void startCam(Player target) {
        UUID vid = this.camAsk.remove(target.getUniqueId());
        Player v = vid == null ? null : Bukkit.getPlayer(vid);
        if (v == null || !target.getUniqueId().equals(this.calls.get(vid)) || this.cams.containsKey(vid)) {
            return;
        }
        if (System.currentTimeMillis() - this.hurt.getOrDefault(vid, 0L) < 15000L) {
            this.msg(v, "No camera during combat.");
            return;
        }
        if (!v.getWorld().equals(target.getWorld()) || v.getLocation().distanceSquared(target.getLocation()) > 48 * 48) {
            this.msg(v, "Too far for the camera (48 blocks).");
            return;
        }
        if (!this.lookThrough(v, target)) {
            this.msg(v, "Camera is not available.");
            return;
        }
        BukkitTask timeout = Bukkit.getScheduler().runTaskLater(this, () -> this.stopCam(vid), 200L);
        this.cams.put(vid, new Cam(target.getUniqueId(), timeout));
        this.msg(v, "Camera on for 10 seconds. SNEAK to exit.");
    }

    private void stopCam(UUID viewer) {
        Cam cam = this.cams.remove(viewer);
        if (cam == null) {
            return;
        }
        cam.timeout().cancel();
        Player v = Bukkit.getPlayer(viewer);
        if (v != null) {
            this.lookThrough(v, v);
        }
    }

    private void stopWatching(UUID target) {
        new HashMap<UUID, Cam>(this.cams).forEach((v, c) -> {
            if (c.target().equals(target)) {
                this.stopCam((UUID)v);
            }
        });
    }

    @EventHandler
    public void sneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking()) {
            this.stopCam(e.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void damage(EntityDamageByEntityEvent e) {
        Entity entity = e.getEntity();
        if (entity instanceof Player) {
            Player p = (Player)entity;
            this.hurt.put(p.getUniqueId(), System.currentTimeMillis());
            this.stopCam(p.getUniqueId());
        }
    }

    @EventHandler
    public void death(PlayerDeathEvent e) {
        this.stopCam(e.getEntity().getUniqueId());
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
        int screen;
        int page;
        final Map<Integer, UUID> heads = new HashMap<Integer, UUID>();

        Menu() {
        }

        public Inventory getInventory() {
            return this.inv;
        }
    }

    record Cam(UUID target, BukkitTask timeout) {
    }
}
