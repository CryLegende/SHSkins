package org.Cry_Legende.sHSkins.model;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinImageTest {

    private static byte[] image(int type, int colour) throws IOException {
        BufferedImage image = new BufferedImage(64, 64, type);
        image.setRGB(3, 3, colour);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Test
    void memesPixelsMemeEmpreinte() throws IOException {
        assertEquals(SkinImage.hash(image(BufferedImage.TYPE_INT_ARGB, 0xFFFF0000)),
            SkinImage.hash(image(BufferedImage.TYPE_4BYTE_ABGR, 0xFFFF0000)));
        assertNotEquals(SkinImage.hash(image(BufferedImage.TYPE_INT_ARGB, 0xFFFF0000)),
            SkinImage.hash(image(BufferedImage.TYPE_INT_ARGB, 0xFF00FF00)));
    }

    /** Seul l'en-tête est lu : une image géante remplirait la mémoire du proxy si elle était décodée. */
    @Test
    void uneImageGeanteOuAbimeeNEstPasUnSkin() throws Exception {
        byte[] png = image(BufferedImage.TYPE_INT_ARGB, 0xFFFF0000);
        assertTrue(SkinImage.isSkin(png));
        byte[] giant = png.clone();
        ByteBuffer.wrap(giant).putInt(16, 30_000).putInt(20, 30_000);
        assertFalse(SkinImage.isSkin(giant));
        assertFalse(SkinImage.isSkin("<html>maintenance, revenez plus tard</html>".getBytes(StandardCharsets.UTF_8)));
        assertFalse(SkinImage.isSkin(new byte[0]));
        assertFalse(SkinImage.isSkin(null));
    }

    private static SkinData skin(String url, String timestamp) {
        String json = "{\"timestamp\":" + timestamp + ",\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"}}}";
        return new SkinData(Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)), "s");
    }

    @Test
    void memeApparence() {
        SkinData a = skin("http://textures.minecraft.net/texture/abc", "1");
        assertTrue(a.sameLook(skin("http://textures.minecraft.net/texture/abc", "2")));
        assertFalse(a.sameLook(skin("http://textures.minecraft.net/texture/def", "1")));
        assertFalse(a.sameLook(SkinData.NONE));
        assertTrue(SkinData.NONE.sameLook(SkinData.NONE));
        assertEquals("tex:abc", a.refusalKey().orElseThrow());
    }
}
