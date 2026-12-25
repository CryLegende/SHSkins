package org.Cry_Legende.sHSkins.paper;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.Cry_Legende.socle.Tetes;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * La base commune des textures de têtes du serveur : modèles animés, compagnons, box, menus de nos plugins... Une image n'y est qu'une
 * fois, sous son empreinte (la fin de son adresse textures.minecraft.net), et tous les plugins partagent la même tête, sans la date, le
 * pseudo et le compte que les sites de têtes ajoutent à la texture : autant d'octets de moins envoyés à chaque joueur qui la voit.
 * <p>
 * Elle se remplit toute seule, à la première demande d'une image. Rien n'est demandé à Mojang ni écrit sur le disque : l'empreinte suffit,
 * seul le jeu du joueur télécharge l'image.
 */
public final class TextureBase {

    private final Map<String, ItemStack> heads = new ConcurrentHashMap<>();
    private final LongAdder served = new LongAdder();

    /** Tête portant cette image (empreinte, adresse ou base64), à l'appelant ; une tête simple si l'image est illisible. */
    public ItemStack head(String texture) {
        ItemStack shared = shared(texture);
        return shared == null ? ItemStack.of(Material.PLAYER_HEAD) : shared.clone();
    }

    /**
     * Donne à une tête déjà faite le profil commun de son image, sans toucher au reste de l'objet.
     *
     * @return faux si ce n'est pas une tête à image
     */
    public boolean share(ItemStack head) {
        ResolvableProfile profile = head == null || head.getType() != Material.PLAYER_HEAD ? null : head.getData(DataComponentTypes.PROFILE);
        if (profile == null) {
            return false;
        }
        ItemStack shared = profile.properties().stream().filter(p -> p.getName().equals("textures")).findFirst()
            .map(p -> shared(p.getValue())).orElse(null);
        if (shared == null) {
            return false;
        }
        head.setData(DataComponentTypes.PROFILE, shared.getData(DataComponentTypes.PROFILE));
        return true;
    }

    /** Nombre d'images en service. */
    public int size() {
        return heads.size();
    }

    /** Nombre de têtes données ou partagées depuis le démarrage. */
    public long served() {
        return served.sum();
    }

    private ItemStack shared(String texture) {
        String hash = Tetes.empreinte(texture);
        if (hash == null) {
            return null;
        }
        served.increment();
        return heads.computeIfAbsent(hash, Tetes::fabriquer);
    }
}
