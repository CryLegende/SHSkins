package org.Cry_Legende.sHSkins.paper;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.Cry_Legende.sHSkins.model.SkinData;
import org.Cry_Legende.sHSkins.service.SkinRefresher;
import org.Cry_Legende.socle.ecran.Vue;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.List;

/**
 * Change le skin d'un joueur connecté à la demande du proxy (/skin, /shskins remove). Le serveur renvoie le joueur à
 * ceux qui le voient, et à lui-même.
 */
final class SkinApplier implements PluginMessageListener {

    private static final long SETTLED_MS = 5_000;

    private final JavaPlugin plugin;
    private final SkinRegistry registry;

    SkinApplier(JavaPlugin plugin, SkinRegistry registry) {
        this.plugin = plugin;
        this.registry = registry;
    }

    void register() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, SkinRefresher.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, SkinRefresher.CHANNEL, this);
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!SkinRefresher.CHANNEL.equals(channel)) {
            return;
        }
        SkinData skin;
        boolean gentle;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String value = in.readUTF();
            String signature = in.readUTF();
            skin = value.isEmpty() ? SkinData.NONE : new SkinData(value, signature.isEmpty() ? null : signature);
            gentle = in.available() > 0 && in.readBoolean();
        } catch (IOException e) {
            plugin.getSLF4JLogger().warn("Skin illisible recu pour {}", player.getName());
            return;
        }
        player.getScheduler().run(plugin, task -> apply(player, skin, gentle), null);
    }

    /** @param gentle skin arrive apres le joueur, qui n'a rien demande : il ne derange pas ce qu'il fait, le proxy le reproposera */
    private void apply(Player player, SkinData skin, boolean gentle) {
        if (gentle && worn(player).sameLook(skin)) {
            answer(player, SkinRefresher.APPLIED);
            return;
        }
        // Le renvoi au client le ferait descendre de sa monture sans que le serveur le sache
        if (player.getVehicle() != null) {
            answer(player, SkinRefresher.RIDING);
            return;
        }
        if (player.isDead() || player.isSleeping() || gentle && busy(player)) {
            answer(player, SkinRefresher.BUSY);
            return;
        }
        // Ce qu'il porte sur lui (compagnon, pseudo flottant) : posé à nouveau après le renvoi
        List<Entity> passengers = List.copyOf(player.getPassengers());
        passengers.forEach(player::removePassenger);
        player.closeInventory();
        PlayerProfile profile = player.getPlayerProfile();
        profile.removeProperty("textures");
        if (!skin.none()) {
            profile.setProperty(new ProfileProperty("textures", skin.value(), skin.signature()));
        }
        player.setPlayerProfile(profile);
        if (!passengers.isEmpty()) {
            player.getScheduler().runDelayed(plugin, task -> passengers.stream()
                .filter(Entity::isValid).forEach(player::addPassenger), null, 2L);
        }
        registry.remember(player.getUniqueId(), player.getName(), skin);
        answer(player, SkinRefresher.APPLIED);
    }

    /** Un menu ouvert se fermerait, des ailes deployees se replieraient, une scene plein ecran serait coupee, et un joueur qui vient d'arriver charge encore le monde. */
    private static boolean busy(Player player) {
        InventoryType open = player.getOpenInventory().getType();
        // l'heure d'arrivée sur ce serveur : getTicksLived() continue d'une visite à l'autre
        boolean arriving = System.currentTimeMillis() - player.getLastLogin() < SETTLED_MS;
        return arriving || player.isGliding() || player.hasMetadata(Vue.MARQUE) || open != InventoryType.CRAFTING && open != InventoryType.CREATIVE;
    }

    private static SkinData worn(Player player) {
        for (ProfileProperty property : player.getPlayerProfile().getProperties()) {
            if (property.getName().equals("textures")) {
                return new SkinData(property.getValue(), property.getSignature());
            }
        }
        return SkinData.NONE;
    }

    private void answer(Player player, int result) {
        player.sendPluginMessage(plugin, SkinRefresher.CHANNEL, new byte[]{(byte) result});
    }
}
