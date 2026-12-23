package org.Cry_Legende.sHSkins.command;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import org.Cry_Legende.sHSkins.SHSkins;
import org.Cry_Legende.sHSkins.config.ConfigException;
import org.Cry_Legende.sHSkins.config.Messages;
import org.Cry_Legende.sHSkins.service.SkinRefresher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

/** /shskins reload, remove et allow. */
public class AdminCommand implements SimpleCommand {

    private static final String RELOAD_PERMISSION = "shskins.admin.reload";
    private static final String SKIN_PERMISSION = "shskins.admin.skin";
    private static final Pattern NAME = Pattern.compile("\\.?[A-Za-z0-9_]{1,16}");

    private final SHSkins plugin;
    private final Messages messages;
    private final SkinRefresher refresher;

    public AdminCommand(SHSkins plugin, Messages messages, SkinRefresher refresher) {
        this.plugin = plugin;
        this.messages = messages;
        this.refresher = refresher;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        List<String> allowed = allowed(source);
        if (args.length == 1 && sub.equals("reload") && allowed.contains(sub)) {
            reload(source);
            return;
        }
        if ((sub.equals("remove") || sub.equals("allow")) && allowed.contains(sub)) {
            if (args.length != 2 || !NAME.matcher(args[1]).matches()) {
                send(source, messages.component("skin-usage", "command", sub));
                return;
            }
            String by = source instanceof Player player ? player.getUsername() : "console";
            java.util.function.BiConsumer<String, String> reply =
                (key, name) -> send(source, messages.component(key, "player", name));
            if (sub.equals("remove")) {
                refresher.remove(args[1], by, reply);
            } else {
                refresher.allow(args[1], by, reply);
            }
            return;
        }
        send(source, messages.component("usage", "commands", String.join("|", allowed)));
    }

    private void reload(CommandSource source) {
        try {
            plugin.reload();
            send(source, messages.component("reloaded"));
        } catch (ConfigException e) {
            plugin.getLogger().error("Rechargement impossible, la configuration precedente reste active : {}", e.getMessage());
            send(source, messages.component("reload-failed", "file", e.file(), "error", e.detail()));
        }
    }

    private static List<String> allowed(CommandSource source) {
        List<String> out = new ArrayList<>();
        if (source.hasPermission(RELOAD_PERMISSION)) {
            out.add("reload");
        }
        if (source.hasPermission(SKIN_PERMISSION)) {
            out.add("remove");
            out.add("allow");
        }
        return out;
    }

    private static void send(CommandSource source, Component message) {
        if (message != null) {
            source.sendMessage(message);
        }
    }

    @Override
    public CompletableFuture<List<String>> suggestAsync(Invocation invocation) {
        String[] args = invocation.arguments();
        List<String> allowed = allowed(invocation.source());
        if (args.length <= 1) {
            String typed = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return CompletableFuture.completedFuture(allowed.stream().filter(s -> s.startsWith(typed)).toList());
        }
        if (args.length == 2 && allowed.contains("remove")) {
            String typed = args[1].toLowerCase(Locale.ROOT);
            return CompletableFuture.completedFuture(refresher.onlineNames().stream()
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed)).limit(30).toList());
        }
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return !allowed(invocation.source()).isEmpty();
    }
}
