package net.knightffa.mobile;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import java.util.UUID;
import org.bukkit.plugin.java.JavaPlugin;

/** Only loaded when Simple Voice Chat is on the server. */
class VoiceHook implements VoicechatPlugin, Voice {
    private VoicechatServerApi api;

    static Voice register(JavaPlugin plugin) {
        BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) return null;
        VoiceHook hook = new VoiceHook();
        service.registerPlugin(hook);
        return hook;
    }

    @Override
    public String getPluginId() {
        return "knightmobile";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> api = e.getVoicechat());
    }

    @Override
    public boolean join(UUID a, UUID b, String name) {
        if (api == null) return false;
        VoicechatConnection first = api.getConnectionOf(a);
        VoicechatConnection second = api.getConnectionOf(b);
        if (first == null || second == null || !first.isInstalled() || !second.isInstalled()) return false;
        Group group = api.groupBuilder().setName(name).setPersistent(false).setHidden(true).setType(Group.Type.NORMAL).build();
        first.setGroup(group);
        second.setGroup(group);
        return true;
    }

    @Override
    public void leave(UUID player) {
        if (api == null) return;
        VoicechatConnection connection = api.getConnectionOf(player);
        if (connection != null) connection.setGroup(null);
    }
}
