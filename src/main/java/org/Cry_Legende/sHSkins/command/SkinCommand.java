package org.Cry_Legende.sHSkins.command;

import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import org.Cry_Legende.sHSkins.config.Messages;
import org.Cry_Legende.sHSkins.service.SkinRefresher;

/**
 * /skin : les skins se changent sur le site ; la commande applique tout de suite le choix qui y a été fait.
 */
public class SkinCommand implements SimpleCommand {

    private final Messages messages;
    private final SkinRefresher refresher;

    public SkinCommand(Messages messages, SkinRefresher refresher) {
        this.messages = messages;
        this.refresher = refresher;
    }

    @Override
    public void execute(Invocation invocation) {
        if (invocation.source() instanceof Player player) {
            refresher.command(player);
            return;
        }
        Component message = messages.component("skin-command");
        if (message != null) {
            invocation.source().sendMessage(message);
        }
    }
}
