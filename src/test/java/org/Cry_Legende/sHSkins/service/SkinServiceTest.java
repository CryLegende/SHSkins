package org.Cry_Legende.sHSkins.service;

import org.Cry_Legende.sHSkins.service.SkinService.Status;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Réponses du site : seule une réponse nette (« pas de skin ») fait perdre au joueur le skin qu'il y a choisi. */
class SkinServiceTest {

    private static final byte[] JSON = "{\"error\":\"x\"}".getBytes(StandardCharsets.UTF_8);
    private static final byte[] PAGE = "<html>maintenance</html>".getBytes(StandardCharsets.UTF_8);

    private static byte[] steve() throws Exception {
        return SkinServiceTest.class.getResourceAsStream("/steve.png").readAllBytes();
    }

    @Test
    void unSkinEstUneImage() throws Exception {
        assertEquals(Status.FOUND, SkinService.siteStatus(200, "image/png", steve()));
    }

    @Test
    void pasDeSkinSurLeSite() {
        assertEquals(Status.ABSENT, SkinService.siteStatus(404, "application/json", JSON));
        assertEquals(Status.ABSENT, SkinService.siteStatus(404, "text/html", PAGE));
        assertEquals(Status.ABSENT, SkinService.siteStatus(200, "application/json", JSON));
    }

    @Test
    void leSiteEnPanneNeDitRienDuJoueur() {
        for (int code : new int[] {429, 500, 502, 503}) {
            assertEquals(Status.ERROR, SkinService.siteStatus(code, "application/json", JSON), "code " + code);
            assertEquals(Status.ERROR, SkinService.siteStatus(code, "text/html", PAGE), "code " + code);
        }
        assertEquals(Status.ERROR, SkinService.siteStatus(200, "text/html", PAGE));
        assertEquals(Status.ERROR, SkinService.siteStatus(200, "image/png", new byte[0]));
    }
}
