package org.Cry_Legende.sHSkins.paper;

import org.Cry_Legende.sHSkins.model.SkinData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SkinRegistryTest {

    /** Un pseudo peut avoir deux lignes (ancien fichier, puis réseau) : la recherche par nom rend le skin le plus récent. */
    @Test
    void leSkinLePlusRecentGagnePourUnPseudo() {
        SkinRegistry.Entry ancien = new SkinRegistry.Entry(UUID.randomUUID(), "Cry_Legende", new SkinData("ancien", "s"), 100);
        SkinRegistry.Entry actuel = new SkinRegistry.Entry(UUID.randomUUID(), "cry_legende", new SkinData("actuel", "s"), 200);
        for (List<SkinRegistry.Entry> ordre : List.of(List.of(ancien, actuel), List.of(actuel, ancien))) {
            SkinRegistry registre = new SkinRegistry(null, null);
            ordre.forEach(registre::merge);
            assertEquals("actuel", registre.find("CRY_Legende").orElseThrow().skin().value());
        }
    }
}
