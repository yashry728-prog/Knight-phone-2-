package net.knightffa.phone;

import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;

public class Phone extends JavaPlugin implements Listener, VoicechatPlugin {
    private VoicechatServerApi voice;
    private NamespacedKey key;
    private final Map<UUID, UUID> calls = new HashMap<>();     // player -> partner
    private final Map<UUID, UUID> ringing = new HashMap<>();   // target -> caller
    private final Map<UUID, UUID> camAsk = new HashMap<>();    // target -> viewer
    private final Map<UUID, Cam> cams = new HashMap<>();       // viewer -> state
    private final Map<UUID, Long> hurt = new HashMap<>();

    record Cam(UUID target, Location from, GameMode mode) {}
    static class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, UUID> heads = new HashMap<>();
        public Inventory getInventory() { return inv; }
    }

    @Override public void onEnable() {
        key = new NamespacedKey(this, "phone");
        getServer().getPluginManager().registerEvents(this, this);
        BukkitVoicechatService svc = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (svc != null) svc.registerPlugin(this);
    }
    @Override public void onDisable() {
        new ArrayList<>(cams.keySet()).forEach(this::stopCam);
    }
    @Override public String getPluginId() { return "knightphone"; }
    @Override public void initialize(VoicechatApi api) {}
    @Override public void registerEvents(EventRegistration reg) {
        reg.registerEvent(VoicechatServerStartedEvent.class, e -> voice = e.getVoicechat());
    }

    private void msg(Player p, String s) { p.sendMessage("§b[Phone] §f" + s); }

    private ItemStack phone() {
        ItemStack i = new ItemStack(Material.RECOVERY_COMPASS);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName("§b§lKnight Phone");
        m.getPersistentDataContainer().set(key, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        i.setItemMeta(m);
        return i;
    }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player p)) return true;
        switch (a.length == 0 ? "" : a[0].toLowerCase()) {
            case "" -> { if (p.hasPermission("phone.give")) p.getInventory().addItem(phone()); }
            case "accept" -> accept(p);
            case "deny" -> {
                UUID from = ringing.remove(p.getUniqueId());
                Player o = from == null ? null : Bukkit.getPlayer(from);
                if (o != null) msg(o, p.getName() + " declined.");
            }
            case "hangup" -> hangup(p.getUniqueId());
            case "camaccept" -> startCam(p);
            case "camstop" -> stopCam(p.getUniqueId());
        }
        return true;
    }

    @EventHandler public void giveAlias(PlayerCommandPreprocessEvent e) {
        String cmd = e.getMessage().toLowerCase().trim();
        if (cmd.matches("/give( @s)? phone") && e.getPlayer().hasPermission("phone.give")) {
            e.setCancelled(true);
            e.getPlayer().getInventory().addItem(phone());
        }
    }

    @EventHandler public void use(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getAction().isRightClick()) return;
        ItemStack i = e.getItem();
        if (i == null || !i.hasItemMeta() || !i.getItemMeta().getPersistentDataContainer().has(key)) return;
        e.setCancelled(true);
        open(e.getPlayer());
    }

    private ItemStack button(Material type, String name) {
        ItemStack i = new ItemStack(type);
        ItemMeta m = i.getItemMeta();
        m.setDisplayName(name);
        i.setItemMeta(m);
        return i;
    }

    private void open(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 54, "§8Knight Phone");
        if (calls.containsKey(p.getUniqueId())) {
            menu.inv.setItem(20, button(Material.SPYGLASS, "§bCamera"));
            menu.inv.setItem(24, button(Material.RED_DYE, "§cHang up"));
        } else {
            int slot = 0;
            for (Player o : Bukkit.getOnlinePlayers()) {
                if (o.equals(p) || !p.canSee(o) || slot >= 54) continue;
                ItemStack head = new ItemStack(Material.PLAYER_HEAD);
                SkullMeta m = (SkullMeta) head.getItemMeta();
                m.setOwningPlayer(o);
                m.setDisplayName("§aCall " + o.getName());
                head.setItemMeta(m);
                menu.heads.put(slot, o.getUniqueId());
                menu.inv.setItem(slot++, head);
            }
        }
        p.openInventory(menu.inv);
    }

    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != menu.inv) return;
        Player p = (Player) e.getWhoClicked();
        UUID partner = calls.get(p.getUniqueId());
        if (partner != null) {
            if (e.getSlot() == 24) { p.closeInventory(); hangup(p.getUniqueId()); }
            if (e.getSlot() == 20) {
                p.closeInventory();
                Player o = Bukkit.getPlayer(partner);
                if (o == null) return;
                camAsk.put(o.getUniqueId(), p.getUniqueId());
                ask(o, p.getName() + " wants to see your camera.", "/phone camaccept", null);
            }
            return;
        }
        UUID id = menu.heads.get(e.getSlot());
        Player o = id == null ? null : Bukkit.getPlayer(id);
        if (o == null) return;
        p.closeInventory();
        if (calls.containsKey(id) || ringing.containsKey(id)) { msg(p, "Line is busy."); return; }
        ringing.put(id, p.getUniqueId());
        msg(p, "Calling " + o.getName() + "...");
        o.playSound(o.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.5f);
        ask(o, p.getName() + " is calling you.", "/phone accept", "/phone deny");
        Bukkit.getScheduler().runTaskLater(this, () -> ringing.remove(id, p.getUniqueId()), 600);
    }

    private void ask(Player p, String text, String yes, String no) {
        Component c = Component.text("[Phone] " + text + " ")
            .append(Component.text("[ACCEPT]", NamedTextColor.GREEN).clickEvent(ClickEvent.runCommand(yes)));
        if (no != null) c = c.append(Component.text(" [DENY]", NamedTextColor.RED).clickEvent(ClickEvent.runCommand(no)));
        p.sendMessage(c);
    }

    private void accept(Player p) {
        UUID from = ringing.remove(p.getUniqueId());
        Player o = from == null ? null : Bukkit.getPlayer(from);
        if (o == null || calls.containsKey(from) || calls.containsKey(p.getUniqueId())) return;
        VoicechatConnection a = voice == null ? null : voice.getConnectionOf(p.getUniqueId());
        VoicechatConnection b = voice == null ? null : voice.getConnectionOf(from);
        if (a == null || b == null || !a.isInstalled() || !b.isInstalled()) {
            msg(p, "Both players need the Simple Voice Chat mod.");
            msg(o, "Both players need the Simple Voice Chat mod.");
            return;
        }
        Group g = voice.groupBuilder().setName("call-" + o.getName()).setPersistent(false)
                .setHidden(true).setType(Group.Type.NORMAL).build();
        a.setGroup(g);
        b.setGroup(g);
        calls.put(p.getUniqueId(), from);
        calls.put(from, p.getUniqueId());
        msg(p, "Connected. Right-click the phone for camera / hang up.");
        msg(o, "Connected. Right-click the phone for camera / hang up.");
    }

    private void hangup(UUID id) {
        UUID other = calls.remove(id);
        if (other == null) return;
        calls.remove(other);
        for (UUID u : List.of(id, other)) {
            stopCam(u);
            VoicechatConnection c = voice == null ? null : voice.getConnectionOf(u);
            if (c != null) c.setGroup(null);
            Player p = Bukkit.getPlayer(u);
            if (p != null) msg(p, "Call ended.");
        }
    }

    private void startCam(Player target) {
        UUID vid = camAsk.remove(target.getUniqueId());
        Player v = vid == null ? null : Bukkit.getPlayer(vid);
        if (v == null || !target.getUniqueId().equals(calls.get(vid)) || cams.containsKey(vid)) return;
        if (cams.containsKey(target.getUniqueId())) return;
        if (System.currentTimeMillis() - hurt.getOrDefault(vid, 0L) < 15000) { msg(v, "No camera during combat."); return; }
        cams.put(vid, new Cam(target.getUniqueId(), v.getLocation(), v.getGameMode()));
        v.setGameMode(GameMode.SPECTATOR);
        v.teleport(target.getLocation());
        v.setSpectatorTarget(target);
        msg(v, "Camera on. Press SNEAK to exit.");
    }

    private void stopCam(UUID viewer) {
        Cam cam = cams.remove(viewer);
        Player v = Bukkit.getPlayer(viewer);
        if (cam == null || v == null) return;
        v.setSpectatorTarget(null);
        v.teleport(cam.from());
        v.setGameMode(cam.mode());
    }

    private void stopWatching(UUID target) {
        new HashMap<>(cams).forEach((v, c) -> { if (c.target().equals(target)) stopCam(v); });
    }

    @EventHandler public void unspectate(PlayerStopSpectatingEntityEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (cams.containsKey(id)) Bukkit.getScheduler().runTask(this, () -> stopCam(id));
    }
    @EventHandler public void damage(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Player p) hurt.put(p.getUniqueId(), System.currentTimeMillis());
    }
    @EventHandler public void death(PlayerDeathEvent e) { stopWatching(e.getEntity().getUniqueId()); }
    @EventHandler public void world(PlayerChangedWorldEvent e) { stopWatching(e.getPlayer().getUniqueId()); }
    @EventHandler public void quit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        stopCam(id);
        stopWatching(id);
        hangup(id);
        ringing.remove(id);
        ringing.values().remove(id);
        camAsk.remove(id);
    }
}
