package net.knightffa.admin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.List;

public final class KnightAdmin extends JavaPlugin {
    private BukkitTask task;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        // Take over /restart from the built-in command
        for (String name : List.of("restart", "update", "bug")) {
            getServer().getCommandMap().getKnownCommands().put(name, getCommand(name));
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("knightadmin.use")) {
            sender.sendMessage(text("&cYou don't have permission."));
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("cancel")) {
            if (task == null) {
                sender.sendMessage(text("&cNothing to cancel."));
            } else {
                task.cancel();
                task = null;
                Bukkit.broadcast(text("&aCancelled."));
            }
            return true;
        }
        if (task != null) {
            sender.sendMessage(text("&cA countdown is already running. Use /" + label + " cancel"));
            return true;
        }

        String key = command.getName();
        Component title = text(getConfig().getString(key + ".title", ""));
        String subtitle = getConfig().getString(key + ".subtitle", "");

        task = new BukkitRunnable() {
            int left = Math.max(1, getConfig().getInt("countdown", 10));

            @Override
            public void run() {
                if (left <= 0) {
                    cancel();
                    Component kick = title.append(Component.newline()).append(text(subtitle));
                    for (Player p : List.copyOf(Bukkit.getOnlinePlayers())) p.kick(kick);
                    Bukkit.shutdown();
                    return;
                }
                Title screen = Title.title(title, text(subtitle + " &7(" + left + ")"),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ZERO));
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showTitle(screen);
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
                }
                left--;
            }
        }.runTaskTimer(this, 0L, 20L);
        return true;
    }

    private static Component text(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }
}
